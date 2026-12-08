package com.pawmap.geocoding.domain;

/**
 * 장소명 검색어. 앞뒤 공백을 제거해 저장한다.
 */
public record SearchKeyword(String value) {

	public static final int MAX_LENGTH = 50;

	public SearchKeyword {
		if (value == null) {
			throw new IllegalArgumentException("검색어는 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.isEmpty()) {
			throw new IllegalArgumentException("검색어는 비어 있을 수 없습니다");
		}
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("검색어는 " + MAX_LENGTH + "자 이하여야 합니다: " + value.length());
		}
	}

}
