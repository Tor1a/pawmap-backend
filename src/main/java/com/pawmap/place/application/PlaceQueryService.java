package com.pawmap.place.application;

import java.util.List;

import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소 조회 유스케이스.
 * <p>
 * 한 번의 조회가 여러 쿼리로 나뉠 수 있으므로(목록의 id 조회 → 로딩, 상세의 허용 반려동물 지연 로딩), 모두 같은 시점의
 * 스냅샷을 보도록 REPEATABLE READ 로 읽는다.
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PlaceQueryService {

	private final PlaceRepository placeRepository;

	public PlaceQueryService(PlaceRepository placeRepository) {
		this.placeRepository = placeRepository;
	}

	public List<PlaceResult> searchNearby(SearchNearbyPlacesQuery query) {
		Location center = new Location(query.lat(), query.lng());
		SearchRadius radius = new SearchRadius(query.radiusMeters());
		List<Place> places = (query.petType() == null) ? placeRepository.findNearby(center, radius)
				: placeRepository.findNearbyAllowing(center, radius, PetType.valueOf(query.petType()));
		return places.stream().map(PlaceResult::from).toList();
	}

	public PlaceResult getPlace(long id) {
		if (!PlaceId.isValid(id)) { // PlaceId가 될 수 없는 값은 존재할 수 없는 장소 → 404 (명세)
			throw new PlaceNotFoundException(id);
		}
		return placeRepository.findById(new PlaceId(id))
			.filter(place -> !place.isRetired())
			.map(PlaceResult::from)
			.orElseThrow(() -> new PlaceNotFoundException(id));
	}

	/**
	 * 장소가 있고 은퇴하지 않았는지. 다른 컨텍스트(리뷰)가 장소를 볼 수 있는지 확인하는 데 쓴다.
	 */
	public boolean isVisible(long placeId) {
		if (!PlaceId.isValid(placeId)) {
			return false;
		}
		return placeRepository.findById(new PlaceId(placeId)).filter(place -> !place.isRetired()).isPresent();
	}

}
