package com.pawmap.place.infrastructure;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;
import com.pawmap.place.domain.SourceRecordId;

import org.springframework.stereotype.Repository;

@Repository
class JpaPlaceRepository implements PlaceRepository {

	private final PlaceJpaRepository jpaRepository;

	/** advisory lock 네임스페이스. 신고(report)의 잠금과 겹치지 않게 다른 classId 를 쓴다. */
	static final int SUBMISSION_LOCK_CLASS = 1001;

	JpaPlaceRepository(PlaceJpaRepository jpaRepository) {
		this.jpaRepository = jpaRepository;
	}

	@Override
	public Place save(Place place) {
		return jpaRepository.save(place);
	}

	@Override
	public Optional<Place> findById(PlaceId id) {
		return jpaRepository.findById(id.value());
	}

	@Override
	public void delete(Place place) {
		jpaRepository.delete(place);
	}

	@Override
	public List<Place> findNearby(Location center, SearchRadius radius) {
		return loadInOrder(jpaRepository.findIdsWithin(center.lat(), center.lng(), radius.meters()));
	}

	@Override
	public List<Place> findNearbyAllowing(Location center, SearchRadius radius, PetType petType) {
		return loadInOrder(
				jpaRepository.findIdsWithinAllowing(center.lat(), center.lng(), radius.meters(), petType.name()));
	}

	@Override
	public List<Place> findNearbyIncludingRetired(Location center, SearchRadius radius) {
		return loadInOrder(jpaRepository.findIdsWithinIncludingRetired(center.lat(), center.lng(), radius.meters()));
	}

	@Override
	public Optional<Place> findBySourceRecord(PetDataSource source, SourceRecordId sourceRecordId) {
		return jpaRepository.findBySourceRecord(source, sourceRecordId.value());
	}

	@Override
	public Set<String> findSourceRecordIds(PetDataSource source) {
		return jpaRepository.findSourceRecordIds(source.name());
	}

	@Override
	public Map<String, LocalDate> findVerifiedOnBySourceRecordId(PetDataSource source) {
		Map<String, LocalDate> result = new HashMap<>();
		for (Object[] row : jpaRepository.findVerifiedOnRows(source.name())) {
			result.put((String) row[0], toLocalDate(row[1]));
		}
		return result;
	}

	private static LocalDate toLocalDate(Object value) {
		return value instanceof LocalDate date ? date : ((java.sql.Date) value).toLocalDate();
	}

	@Override
	public List<PlaceId> findIdsByKakaoLinkStatus(KakaoLinkStatus status) {
		return jpaRepository.findIdsByKakaoLinkStatus(status).stream().map(PlaceId::new).toList();
	}

	@Override
	public long count() {
		return jpaRepository.count();
	}

	/**
	 * 거리순 id 목록으로 애그리거트를 한 번에(허용 반려동물·동반 근거 포함) 읽고, id 순서를 유지한다.
	 * <p>
	 * 두 쿼리가 같은 스냅샷을 읽는지는 호출하는 트랜잭션의 격리 수준에 달려 있다 (PlaceQueryService 는 REPEATABLE READ).
	 * READ COMMITTED 로 호출하면 그 사이에 삭제된 장소가 두 번째 결과에 없을 수 있으므로 건너뛴다.
	 */
	private List<Place> loadInOrder(List<Long> orderedIds) {
		if (orderedIds.isEmpty()) {
			return List.of();
		}
		Map<Long, Place> byId = jpaRepository.findAllWithPetsAndPoliciesByIdIn(orderedIds.toArray(Long[]::new))
			.stream()
			.collect(Collectors.toMap(p -> p.id().orElseThrow().value(), Function.identity()));
		return orderedIds.stream().map(byId::get).filter(Objects::nonNull).toList();
	}

	@Override
	public void lockForSubmission() {
		jpaRepository.advisoryXactLock(SUBMISSION_LOCK_CLASS, 0);
	}

}
