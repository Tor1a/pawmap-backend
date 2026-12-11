package com.pawmap.place.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceMatcher;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;
import com.pawmap.place.domain.SourceRecordId;
import com.pawmap.place.domain.SubmittedVisitArea;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 장소 제보. 같은 장소가 있으면 그 장소에 연결하고, 없으면 USER 근거로 새 장소를 만든다. 리뷰는 커밋 뒤
 * {@link PlaceSubmitted} 이벤트로 리뷰 컨텍스트가 만든다(한 트랜잭션에 한 애그리거트).
 */
@Service
@Transactional
public class PlaceSubmissionService {

	static final SearchRadius NEARBY_RADIUS = new SearchRadius(100);

	static final int MAX_NEARBY = 10;

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final PlaceRepository placeRepository;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final PlaceMatcher matcher = new PlaceMatcher();

	public PlaceSubmissionService(PlaceRepository placeRepository, ApplicationEventPublisher events, Clock clock) {
		this.placeRepository = placeRepository;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * 제보 위치에서 100m 안의 보이는 장소, 가까운 순 최대 10개.
	 * @throws InvalidSubmissionException 위치가 범위를 벗어날 때
	 */
	@Transactional(readOnly = true)
	public List<SubmissionCandidateResult> nearby(double lat, double lng) {
		Location center = location(lat, lng);
		return placeRepository.findNearby(center, NEARBY_RADIUS)
			.stream()
			.limit(MAX_NEARBY)
			.map(place -> new SubmissionCandidateResult(place.id().orElseThrow().value(), place.name().value(),
					place.category().name(), place.location().lat(), place.location().lng(),
					Math.round(center.distanceMetersTo(place.location()))))
			.toList();
	}

	/**
	 * @throws InvalidSubmissionException 이름·카테고리·위치·반려동물·동반 구역이 규칙에 맞지 않을 때
	 */
	public PlaceSubmissionResult submit(long memberId, SubmitPlaceCommand command) {
		PlaceName name = placeName(command.name());
		PlaceCategory category = toEnum(command.category(), PlaceCategory.class, "category");
		Location location = location(command.lat(), command.lng());
		PetPolicyEvidence evidence = userEvidence(command.review());

		// 같은 곳을 동시에 제보해도 장소가 둘 생기지 않도록 후보 조회부터 생성까지 한 번에 하나씩 한다
		placeRepository.lockForSubmission();
		Optional<Place> same = matcher.findSubmissionMatch(name, location,
				placeRepository.findNearbyIncludingRetired(location, matcher.candidateRadius()));
		Place place;
		if (same.isPresent()) {
			place = same.get();
			if (place.isRetired()) {
				place.reviveBySubmission(evidence, memberId);
			}
		}
		else {
			place = placeRepository.save(Place.submit(name, category, location, evidence, memberId));
		}
		long placeId = place.id().orElseThrow().value();
		events.publishEvent(new PlaceSubmitted(placeId, memberId, command.review()));
		return new PlaceSubmissionResult(placeId, same.isPresent());
	}

	/**
	 * 제보 리뷰의 체크 항목(함께 간 반려동물, 동반 구역)을 도메인 값으로 바꿔 USER 근거를 만든다.
	 */
	private PetPolicyEvidence userEvidence(SubmittedReview review) {
		if (review == null) {
			throw new InvalidSubmissionException("review 는 필수입니다");
		}
		Set<PetType> pets = EnumSet.noneOf(PetType.class);
		if (review.pets() != null) {
			review.pets().forEach(pet -> pets.add(toEnum(pet, PetType.class, "review.pets")));
		}
		if (pets.isEmpty()) {
			throw new InvalidSubmissionException("함께 간 반려동물을 하나 이상 골라야 합니다");
		}
		SubmittedVisitArea area = toEnum(review.visitedArea(), SubmittedVisitArea.class, "review.visitedArea");
		return PetPolicyEvidence.userSubmitted(new SourceRecordId(UUID.randomUUID().toString()), pets, area,
				LocalDate.now(clock.withZone(SEOUL)));
	}

	private static PlaceName placeName(String raw) {
		try {
			return new PlaceName(raw == null ? "" : raw.strip());
		}
		catch (IllegalArgumentException e) {
			throw new InvalidSubmissionException(e.getMessage());
		}
	}

	private static Location location(double lat, double lng) {
		try {
			return new Location(lat, lng);
		}
		catch (IllegalArgumentException e) {
			throw new InvalidSubmissionException(e.getMessage());
		}
	}

	private static <E extends Enum<E>> E toEnum(String raw, Class<E> type, String field) {
		try {
			return Enum.valueOf(type, raw == null ? "" : raw);
		}
		catch (IllegalArgumentException e) {
			throw new InvalidSubmissionException("알 수 없는 " + field + ": " + raw);
		}
	}

}
