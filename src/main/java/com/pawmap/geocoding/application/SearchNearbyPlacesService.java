package com.pawmap.geocoding.application;

import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.SearchKeyword;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 장소 이름으로 좌표 반경 안의 카카오 장소를 가까운 순으로 찾는다. 매칭 판단은 하지 않는다.
 */
@Service
public class SearchNearbyPlacesService {

	static final int SIZE = 15;

	private final LocationSearcher searcher;

	public SearchNearbyPlacesService(LocationSearcher searcher) {
		this.searcher = searcher;
	}

	/** 설정(인증키 등)이 갖춰져 검색할 수 있는지. */
	public boolean isAvailable() {
		return searcher.isAvailable();
	}

	/**
	 * 이름이 검색어로 올바르지 않으면(빈 값·길이 초과) 빈 목록을 준다.
	 * 설정이 없으면 {@link LocationSearchUnavailableException}, 검색 실패는 그대로 던진다.
	 */
	public List<NearbyPlaceResult> search(String name, double lat, double lng, int radiusMeters) {
		SearchKeyword keyword;
		try {
			keyword = new SearchKeyword(name);
		}
		catch (IllegalArgumentException e) {
			return List.of();
		}
		Coordinates center = new Coordinates(lat, lng);
		if (!searcher.isAvailable()) {
			throw new LocationSearchUnavailableException("위치 검색이 설정되지 않았습니다");
		}
		return searcher.searchPlacesNear(keyword, center, radiusMeters, SIZE)
			.stream()
			.map(NearbyPlaceResult::from)
			.toList();
	}
}
