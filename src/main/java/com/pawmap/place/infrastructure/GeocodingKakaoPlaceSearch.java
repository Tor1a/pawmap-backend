package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Optional;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearchUnavailableException;
import com.pawmap.geocoding.application.NearbyPlaceResult;
import com.pawmap.geocoding.application.SearchNearbyPlacesService;
import com.pawmap.place.application.KakaoPlaceSearch;
import com.pawmap.place.application.KakaoPlaceSearchUnavailableException;
import com.pawmap.place.domain.KakaoPlaceCandidate;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PlaceName;

import org.springframework.stereotype.Component;

/**
 * geocoding 컨텍스트의 application 서비스로 카카오 장소를 찾는 어댑터. 장소의 값 객체로 바꿀 수 없는 결과는 건너뛴다.
 * <p>
 * geocoding 의 장애 실패({@link LocationSearchFailedException#serviceUnavailable()})와 설정 없음은
 * {@link KakaoPlaceSearchUnavailableException} 으로 바꾸고, 그 밖의 실패는 그대로 던진다.
 */
@Component
class GeocodingKakaoPlaceSearch implements KakaoPlaceSearch {

	private final SearchNearbyPlacesService searchNearbyPlacesService;

	GeocodingKakaoPlaceSearch(SearchNearbyPlacesService searchNearbyPlacesService) {
		this.searchNearbyPlacesService = searchNearbyPlacesService;
	}

	@Override
	public boolean isAvailable() {
		return searchNearbyPlacesService.isAvailable();
	}

	@Override
	public List<KakaoPlaceCandidate> searchNear(PlaceName name, Location center, int radiusMeters) {
		List<NearbyPlaceResult> results;
		try {
			results = searchNearbyPlacesService.search(name.value(), center.lat(), center.lng(), radiusMeters);
		}
		catch (LocationSearchUnavailableException e) {
			throw new KakaoPlaceSearchUnavailableException("카카오 장소 검색이 설정되지 않음");
		}
		catch (LocationSearchFailedException e) {
			if (e.serviceUnavailable()) {
				// 원인 예외의 메시지에 외부 정보가 섞일 수 있어 연결하지 않는다
				throw new KakaoPlaceSearchUnavailableException("카카오 장소 검색 장애");
			}
			throw e;
		}
		return results.stream()
			.map(GeocodingKakaoPlaceSearch::toCandidate)
			.flatMap(Optional::stream)
			.toList();
	}

	private static Optional<KakaoPlaceCandidate> toCandidate(NearbyPlaceResult result) {
		try {
			return Optional.of(new KakaoPlaceCandidate(new KakaoPlaceId(result.kakaoPlaceId()),
					new PlaceName(result.name()), new Location(result.lat(), result.lng())));
		}
		catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

}
