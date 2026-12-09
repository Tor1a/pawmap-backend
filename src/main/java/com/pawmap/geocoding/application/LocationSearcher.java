package com.pawmap.geocoding.application;

import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.NearbyPlace;
import com.pawmap.geocoding.domain.SearchKeyword;
import java.util.List;

/**
 * 검색어로 위치 후보를 찾는 외부 검색기. 구현은 infrastructure에 둔다.
 * 검색 실패 시 RuntimeException(구현은 {@link LocationSearchFailedException})을 던진다.
 */
public interface LocationSearcher {

	/** 설정(인증키 등)이 갖춰져 검색할 수 있는지. */
	boolean isAvailable();

	/** 동네(주소) 후보를 찾는다. */
	List<LocationCandidate> searchRegions(SearchKeyword keyword, int size);

	/** 장소(키워드) 후보를 찾는다. */
	List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size);

	/** 중심 좌표 반경(미터) 안에서 검색어에 맞는 장소를 가까운 순으로 찾는다. */
	List<NearbyPlace> searchPlacesNear(SearchKeyword keyword, Coordinates center, int radiusMeters, int size);
}
