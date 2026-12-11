package com.pawmap.review.presentation;

import com.pawmap.member.application.AuthenticatedMember;
import com.pawmap.review.application.ReviewService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 리뷰 조회. 공개 경로(GET /api/places/**)는 Bearer 토큰을 무시하므로 "내가 쓴 리뷰인지"는 여기서 준다.
 */
@RestController
class MyReviewController {

	private final ReviewService reviewService;

	MyReviewController(ReviewService reviewService) {
		this.reviewService = reviewService;
	}

	@GetMapping("/api/members/me/reviews")
	MyReviewsResponse mine(@AuthenticationPrincipal AuthenticatedMember member, @RequestParam long placeId) {
		return MyReviewsResponse.from(reviewService.mine(member.memberId(), placeId));
	}

}
