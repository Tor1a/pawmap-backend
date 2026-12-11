package com.pawmap.place.presentation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.pawmap.place.application.SubmitPlaceCommand;
import com.pawmap.place.application.SubmittedReview;
import com.pawmap.review.application.ReviewCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * openapi.yaml 의 PlaceSubmissionRequest. 이름·카테고리·위치는 제보 서비스가, 리뷰는 리뷰 서비스가 검증한다 (모두 400).
 */
record PlaceSubmissionRequest(String name, String category, @NotNull Double lat, @NotNull Double lng,
		@NotNull @Valid Review review) {

	record Review(List<String> pets, List<String> sizes, String visitedArea, @NotNull Boolean revisit,
			String comment) {

	}

	SubmitPlaceCommand toCommand() {
		return new SubmitPlaceCommand(name, category, lat, lng, new SubmittedReview(toSet(review.pets()),
				toSet(review.sizes()), review.visitedArea(), review.revisit(), review.comment()));
	}

	ReviewCommand toReviewCommand() {
		return new ReviewCommand(toSet(review.pets()), toSet(review.sizes()), review.visitedArea(), review.revisit(),
				review.comment());
	}

	/** 중복은 하나로 합친다. null 원소는 그대로 넘겨 서비스가 400 으로 거부하게 한다. */
	private static Set<String> toSet(List<String> values) {
		return values == null ? Set.of() : new HashSet<>(values);
	}

}
