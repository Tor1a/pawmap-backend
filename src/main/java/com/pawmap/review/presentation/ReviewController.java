package com.pawmap.review.presentation;

import com.pawmap.member.application.AuthenticatedMember;
import com.pawmap.review.application.ReviewQueryService;
import com.pawmap.review.application.ReviewService;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 리뷰 쓰기·수정·삭제(인증 필요: SecurityConfig 의 GET 이 아닌 요청)와 공개 목록·요약(GET /api/places/**).
 */
@RestController
class ReviewController {

	private final ReviewService reviewService;

	private final ReviewQueryService reviewQueryService;

	ReviewController(ReviewService reviewService, ReviewQueryService reviewQueryService) {
		this.reviewService = reviewService;
		this.reviewQueryService = reviewQueryService;
	}

	@GetMapping("/api/places/{placeId}/reviews")
	ReviewPageResponse list(@PathVariable long placeId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return ReviewPageResponse.from(reviewQueryService.list(placeId, page, size));
	}

	@GetMapping("/api/places/{placeId}/review-summary")
	ReviewSummaryResponse summary(@PathVariable long placeId) {
		return ReviewSummaryResponse.from(reviewQueryService.summary(placeId));
	}

	@PostMapping("/api/places/{placeId}/reviews")
	@ResponseStatus(HttpStatus.CREATED)
	ReviewResponse write(@AuthenticationPrincipal AuthenticatedMember member, @PathVariable long placeId,
			@Valid @RequestBody ReviewRequest request) {
		return ReviewResponse.from(reviewService.write(member.memberId(), placeId, request.toCommand()));
	}

	@PutMapping("/api/reviews/{reviewId}")
	ReviewResponse edit(@AuthenticationPrincipal AuthenticatedMember member, @PathVariable long reviewId,
			@Valid @RequestBody ReviewRequest request) {
		return ReviewResponse.from(reviewService.edit(member.memberId(), reviewId, request.toCommand()));
	}

	@DeleteMapping("/api/reviews/{reviewId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal AuthenticatedMember member, @PathVariable long reviewId) {
		reviewService.delete(member.memberId(), reviewId);
	}

}
