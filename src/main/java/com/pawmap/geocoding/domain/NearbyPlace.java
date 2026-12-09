package com.pawmap.geocoding.domain;

import java.util.Objects;

/**
 * 좌표 주변에서 찾은 카카오 장소. kakaoPlaceId는 카카오 장소 ID(숫자 문자열)다.
 */
public record NearbyPlace(String kakaoPlaceId, String name, Coordinates coordinates) {

	public NearbyPlace {
		Objects.requireNonNull(coordinates, "coordinates");
		if (kakaoPlaceId == null || kakaoPlaceId.isBlank()) {
			throw new IllegalArgumentException("카카오 장소 ID는 비어 있을 수 없습니다");
		}
		kakaoPlaceId = kakaoPlaceId.strip();
		if (!kakaoPlaceId.chars().allMatch(ch -> ch >= '0' && ch <= '9')) {
			throw new IllegalArgumentException("카카오 장소 ID는 숫자만 허용합니다: " + kakaoPlaceId);
		}
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("장소 이름은 비어 있을 수 없습니다");
		}
		name = name.strip();
	}

}
