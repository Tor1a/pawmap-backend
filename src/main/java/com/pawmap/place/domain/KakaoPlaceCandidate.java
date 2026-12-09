package com.pawmap.place.domain;

import java.util.Objects;

/**
 * 장소 주변에서 찾은 카카오 장소. {@link KakaoPlaceMatcher} 가 장소와 같은지 판정한다.
 */
public record KakaoPlaceCandidate(KakaoPlaceId kakaoPlaceId, PlaceName name, Location location) {

	public KakaoPlaceCandidate {
		Objects.requireNonNull(kakaoPlaceId, "kakaoPlaceId");
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(location, "location");
	}

}
