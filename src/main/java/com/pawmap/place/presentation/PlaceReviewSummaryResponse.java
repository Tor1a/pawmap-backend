package com.pawmap.place.presentation;

import java.util.LinkedHashMap;
import java.util.Map;

import com.pawmap.review.application.ReviewSummaryResult;

/**
 * openapi.yaml 의 ReviewSummary 스키마 (장소 응답용). 리뷰 API 의 응답 타입에 묶이지 않도록 장소 쪽에서 따로 만든다.
 * 키는 enum 이름이고 0 도 포함한다.
 */
record PlaceReviewSummaryResponse(long reviewCount, Map<String, Long> pets, Map<String, Long> sizes,
		Map<String, Long> visitedAreas, long revisitCount) {

	static PlaceReviewSummaryResponse from(ReviewSummaryResult result) {
		Map<String, Long> pets = new LinkedHashMap<>();
		pets.put("DOG", result.dog());
		pets.put("CAT", result.cat());
		Map<String, Long> sizes = new LinkedHashMap<>();
		sizes.put("SMALL", result.small());
		sizes.put("MEDIUM", result.medium());
		sizes.put("LARGE", result.large());
		Map<String, Long> visitedAreas = new LinkedHashMap<>();
		visitedAreas.put("INDOOR", result.indoor());
		visitedAreas.put("OUTDOOR_ONLY", result.outdoorOnly());
		visitedAreas.put("PARTIAL", result.partial());
		return new PlaceReviewSummaryResponse(result.reviewCount(), pets, sizes, visitedAreas, result.revisitCount());
	}

}
