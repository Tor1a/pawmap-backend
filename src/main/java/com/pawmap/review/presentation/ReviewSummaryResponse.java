package com.pawmap.review.presentation;

import java.util.LinkedHashMap;
import java.util.Map;

import com.pawmap.review.application.ReviewSummaryResult;

/**
 * openapi.yaml 의 ReviewSummary 스키마. 키는 enum 이름이고 0 도 포함한다.
 */
record ReviewSummaryResponse(long reviewCount, Map<String, Long> pets, Map<String, Long> sizes,
		Map<String, Long> visitedAreas, long revisitCount) {

	static ReviewSummaryResponse from(ReviewSummaryResult result) {
		return new ReviewSummaryResponse(result.reviewCount(), counts("DOG", result.dog(), "CAT", result.cat()),
				counts("SMALL", result.small(), "MEDIUM", result.medium(), "LARGE", result.large()),
				counts("INDOOR", result.indoor(), "OUTDOOR_ONLY", result.outdoorOnly(), "PARTIAL", result.partial()),
				result.revisitCount());
	}

	private static Map<String, Long> counts(Object... keyValues) {
		Map<String, Long> map = new LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			map.put((String) keyValues[i], (Long) keyValues[i + 1]);
		}
		return map;
	}

}
