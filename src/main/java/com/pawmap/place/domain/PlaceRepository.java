package com.pawmap.place.domain;

import java.util.List;
import java.util.Optional;

public interface PlaceRepository {

	Place save(Place place);

	Optional<Place> findById(PlaceId id);

	/**
	 * 장소와 그 근거를 삭제한다. 마지막 근거가 사라지는 장소에 쓴다.
	 */
	void delete(Place place);

	/**
	 * 중심에서 반경 안에 있는 장소를 가까운 순(같으면 id 오름차순)으로 조회한다.
	 */
	List<Place> findNearby(Location center, SearchRadius radius);

	/**
	 * {@link #findNearby}와 같되, 해당 반려동물을 허용하는 장소만 조회한다.
	 */
	List<Place> findNearbyAllowing(Location center, SearchRadius radius, PetType petType);

}
