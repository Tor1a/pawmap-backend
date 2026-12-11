package com.pawmap.review.presentation;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmap.review.application.ReviewResult;

/**
 * openapi.yaml 의 Review 스키마. comment 는 선택 속성이지만 null 은 허용되지 않으므로, 없으면 키 자체를 생략한다.
 */
record ReviewResponse(long id, String nickname, List<String> pets, List<String> sizes, String visitedArea,
		boolean revisit, @JsonInclude(JsonInclude.Include.NON_NULL) String comment, Instant createdAt,
		Instant updatedAt, boolean hidden) {

	static ReviewResponse from(ReviewResult result) {
		return new ReviewResponse(result.id(), result.nickname(), result.pets(), result.sizes(), result.visitedArea(),
				result.revisit(), result.comment(), result.createdAt(), result.updatedAt(),
				result.hidden());
	}

}
