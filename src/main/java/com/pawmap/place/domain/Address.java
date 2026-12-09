package com.pawmap.place.domain;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record Address(@Column(name = "address", length = MAX_LENGTH) String value) {

	public static final int MAX_LENGTH = 255;

	/** 시·도 행정 단위 접미사. 긴 것부터 본다('특별자치도' 를 '도' 보다 먼저). */
	private static final List<String> PROVINCE_SUFFIXES = List.of("특별자치시", "특별자치도", "특별시", "광역시", "도");

	private static final List<String> CITY_SUFFIXES = List.of("시", "군", "구");

	private static final List<String> TOWN_SUFFIXES = List.of("읍", "면", "동", "리");

	private static final int MIN_REGION_NAME_LENGTH = 2;

	public Address {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("주소는 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("주소는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

	/**
	 * 주소 앞부분의 행정구역 이름에서 행정 단위 접미사를 뗀 이름. 예: '경기도 시흥시 배곧동 …' → [경기, 시흥, 배곧],
	 * '전라남도 무안군 삼향읍 남악리 …' → [전라남, 무안, 삼향, 남악]. 첫 낱말은 시·도 접미사(특별시·광역시·특별자치시·특별자치도·도),
	 * 둘째는 시·군·구, 셋째는 구, 셋째·넷째는 읍·면·동·리로 끝날 때만 본다. 떼고 남은 이름이
	 * {@value #MIN_REGION_NAME_LENGTH}자보다 짧으면(예: '중구' → '중') 뺀다.
	 */
	public List<String> regionNames() {
		String[] tokens = value.split("\\s+");
		List<String> result = new ArrayList<>();
		if (tokens.length > 0) {
			addStripped(result, tokens[0], PROVINCE_SUFFIXES);
		}
		if (tokens.length > 1) {
			addStripped(result, tokens[1], CITY_SUFFIXES);
		}
		if (tokens.length > 2) {
			addStripped(result, tokens[2], List.of("구"));
		}
		for (int i = 2; i < Math.min(tokens.length, 4); i++) {
			addStripped(result, tokens[i], TOWN_SUFFIXES);
		}
		return List.copyOf(result);
	}

	private static void addStripped(List<String> result, String token, List<String> suffixes) {
		for (String suffix : suffixes) {
			if (token.endsWith(suffix) && token.length() > suffix.length()) {
				String name = token.substring(0, token.length() - suffix.length());
				if (name.codePointCount(0, name.length()) >= MIN_REGION_NAME_LENGTH) {
					result.add(name);
				}
				return;
			}
		}
	}

}
