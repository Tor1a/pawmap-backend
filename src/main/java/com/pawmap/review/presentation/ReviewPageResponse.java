package com.pawmap.review.presentation;

import java.util.List;

import com.pawmap.review.application.ReviewPageResult;

/**
 * openapi.yaml 의 ReviewPage 스키마.
 */
record ReviewPageResponse(List<ReviewResponse> items, int page, int size, long totalElements) {

	static ReviewPageResponse from(ReviewPageResult result) {
		return new ReviewPageResponse(result.items().stream().map(ReviewResponse::from).toList(), result.page(),
				result.size(), result.totalElements());
	}

}
