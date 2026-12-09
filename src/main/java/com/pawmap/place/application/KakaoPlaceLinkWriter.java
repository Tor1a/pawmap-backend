package com.pawmap.place.application;

import java.time.Clock;
import java.util.Optional;

import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소 하나의 카카오 연결 상태를 읽고 쓴다. 메서드 호출 하나 = 트랜잭션 하나다.
 * <p>
 * {@link KakaoPlaceLinkService} 가 카카오 검색을 트랜잭션 밖에서 하도록, 읽기와 쓰기를 별도 빈의 트랜잭션으로 나눈다.
 */
@Service
public class KakaoPlaceLinkWriter {

	/** 반영 결과 */
	enum Outcome {

		LINKED,

		NOT_FOUND,

		/** 그사이 장소가 삭제됐거나 이미 확인됐다 */
		SKIPPED

	}

	private final PlaceRepository placeRepository;

	private final Clock clock;

	public KakaoPlaceLinkWriter(PlaceRepository placeRepository, Clock clock) {
		this.placeRepository = placeRepository;
		this.clock = clock;
	}

	/**
	 * 아직 확인하지 않은 장소의 이름과 좌표. 삭제됐거나 이미 확인한 장소면 비어 있다.
	 */
	@Transactional(readOnly = true)
	public Optional<KakaoLinkTarget> findUnchecked(PlaceId placeId) {
		return placeRepository.findById(placeId)
			.filter(place -> place.kakaoLinkStatus() == KakaoLinkStatus.UNCHECKED)
			.map(place -> new KakaoLinkTarget(place.name(), place.address(), place.location()));
	}

	/**
	 * 검색 결과를 장소에 반영한다. 장소를 다시 읽어 그사이 삭제됐거나 이미 확인됐으면 건너뛴다.
	 * @param match 찾은 카카오 장소. 비어 있으면 NOT_FOUND 로 기록한다
	 */
	@Transactional
	public Outcome apply(PlaceId placeId, Optional<KakaoPlaceId> match) {
		Optional<Place> found = placeRepository.findById(placeId);
		if (found.isEmpty() || found.get().kakaoLinkStatus() != KakaoLinkStatus.UNCHECKED) {
			return Outcome.SKIPPED;
		}
		Place place = found.get();
		if (match.isPresent()) {
			place.linkKakaoPlace(match.get(), clock.instant());
		}
		else {
			place.markKakaoPlaceNotFound(clock.instant());
		}
		placeRepository.save(place);
		return match.isPresent() ? Outcome.LINKED : Outcome.NOT_FOUND;
	}

}
