package com.pawmap.review.domain;

public record PlaceId(long value) {

	public PlaceId {
		if (value <= 0) {
			throw new InvalidReviewException("PlaceId 는 양수여야 합니다: " + value);
		}
	}

}
