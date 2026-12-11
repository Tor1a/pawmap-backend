package com.pawmap.member.domain;

import java.util.random.RandomGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 회원 닉네임. 앞뒤 공백을 제거한 1~20 code point.
 */
@Embeddable
public record Nickname(@Column(name = "nickname", nullable = false, length = COLUMN_LENGTH) String value) {

	public static final int MAX_CODE_POINTS = 20;

	/** 한 code point 가 UTF-16 최대 2자라 해도 40자면 충분하지만, 여유를 둔다. */
	static final int COLUMN_LENGTH = 80;

	private static final String FALLBACK_PREFIX = "멍냥이";

	public Nickname {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("닉네임은 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.codePointCount(0, value.length()) > MAX_CODE_POINTS) {
			throw new IllegalArgumentException("닉네임은 " + MAX_CODE_POINTS + "자 이하여야 합니다");
		}
	}

	/**
	 * 제공자가 준 닉네임으로 닉네임을 만든다. 비었거나 너무 길면 "멍냥이" + 4자리 숫자(1000~9999)로 대체한다.
	 */
	public static Nickname fromProvider(String raw, RandomGenerator random) {
		if (raw != null) {
			String stripped = raw.strip();
			if (!stripped.isEmpty() && stripped.codePointCount(0, stripped.length()) <= MAX_CODE_POINTS) {
				return new Nickname(stripped);
			}
		}
		return new Nickname(FALLBACK_PREFIX + random.nextInt(1000, 10000));
	}

}
