package com.pawmap.review.domain;

public record MemberId(long value) {

	public MemberId {
		if (value <= 0) {
			throw new InvalidReviewException("MemberId 는 양수여야 합니다: " + value);
		}
	}

}
