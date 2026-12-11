package com.pawmap.review.domain;

import java.util.Optional;

/**
 * 리뷰 한줄평. 연속 공백을 하나로 줄이고 앞뒤를 정리한 200자 이하 문자열.
 */
public record ReviewComment(String value) {

	public static final int MAX_LENGTH = 200;

	public ReviewComment {
		if (value == null || value.isBlank()) {
			throw new InvalidReviewException("한줄평은 비어 있을 수 없습니다");
		}
		value = normalize(value);
		if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
			throw new InvalidReviewException("한줄평은 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

	/** null 이거나 공백뿐이면 empty. */
	public static Optional<ReviewComment> of(String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		return Optional.of(new ReviewComment(raw));
	}

	private static String normalize(String raw) {
		return raw.strip().replaceAll("\\s+", " ");
	}

}
