package com.pawmap.review.domain;

public record ReviewId(long value) {

	public ReviewId {
		if (value <= 0) {
			throw new InvalidReviewException("ReviewId 는 양수여야 합니다: " + value);
		}
	}

}
