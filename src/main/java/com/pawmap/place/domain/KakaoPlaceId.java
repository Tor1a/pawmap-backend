package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 카카오 장소 ID. 카카오 장소 상세({@code place.map.kakao.com/{id}})를 여는 데 쓴다. ASCII 숫자로만 된 문자열이다.
 */
@Embeddable
public record KakaoPlaceId(@Column(name = "kakao_place_id", length = MAX_LENGTH) String value) {

	public static final int MAX_LENGTH = 20;

	public KakaoPlaceId {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("카카오 장소 ID는 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("카카오 장소 ID는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
		if (!value.chars().allMatch(ch -> ch >= '0' && ch <= '9')) {
			throw new IllegalArgumentException("카카오 장소 ID는 숫자만 허용합니다: " + value);
		}
	}

}
