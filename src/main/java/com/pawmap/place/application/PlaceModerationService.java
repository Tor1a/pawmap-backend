package com.pawmap.place.application;

import java.util.Optional;

import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고로 거르는 회원 제보 장소. 공공데이터 근거가 있는 장소는 신고 대상이 아니다(첫 버전).
 */
@Service
public class PlaceModerationService {

	private final PlaceRepository placeRepository;

	public PlaceModerationService(PlaceRepository placeRepository) {
		this.placeRepository = placeRepository;
	}

	/**
	 * 신고할 수 있는 장소(보이고, 근거가 모두 회원 제보이고, 제보자가 있는 장소)와 제보자. 아니면 비어 있다.
	 */
	@Transactional(readOnly = true)
	public Optional<PlaceReportTarget> reportTarget(long placeId) {
		if (!PlaceId.isValid(placeId)) {
			return Optional.empty();
		}
		return placeRepository.findById(new PlaceId(placeId))
			.filter(Place::isActive)
			.filter(Place::isUserSubmittedOnly)
			.flatMap(place -> place.submittedBy().isPresent()
					? Optional.of(new PlaceReportTarget(placeId, place.submittedBy().getAsLong()))
					: Optional.empty());
	}

	/**
	 * 신고가 쌓인 장소를 숨긴다. 신고 트랜잭션이 커밋된 뒤 새 트랜잭션에서 실행한다. 없으면 무시한다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void hide(long placeId) {
		if (!PlaceId.isValid(placeId)) {
			return;
		}
		placeRepository.findById(new PlaceId(placeId)).ifPresent(Place::hide);
	}

}
