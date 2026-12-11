package com.pawmap.review.presentation;

import java.util.List;

import com.pawmap.review.application.ReviewResult;

/**
 * openapi.yaml 의 MyReviews 스키마.
 */
record MyReviewsResponse(List<ReviewResponse> items) {

	static MyReviewsResponse from(List<ReviewResult> results) {
		return new MyReviewsResponse(results.stream().map(ReviewResponse::from).toList());
	}

}
