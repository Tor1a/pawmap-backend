package com.pawmap.geocoding.application;

import com.pawmap.geocoding.domain.NearbyPlace;

/**
 * 좌표 주변 카카오 장소 조회 결과.
 */
public record NearbyPlaceResult(String kakaoPlaceId, String name, double lat, double lng) {

	public static NearbyPlaceResult from(NearbyPlace place) {
		return new NearbyPlaceResult(place.kakaoPlaceId(), place.name(), place.coordinates().lat(),
				place.coordinates().lng());
	}
}
