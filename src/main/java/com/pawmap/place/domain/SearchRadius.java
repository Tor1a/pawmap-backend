package com.pawmap.place.domain;

/**
 * 반경 검색 거리(미터).
 */
public record SearchRadius(int meters) {

	public SearchRadius {
		if (meters <= 0) {
			throw new IllegalArgumentException("검색 반경은 양수(미터)여야 합니다: " + meters);
		}
	}

}
