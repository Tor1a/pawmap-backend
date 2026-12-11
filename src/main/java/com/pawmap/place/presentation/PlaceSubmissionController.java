package com.pawmap.place.presentation;

import java.util.List;

import com.pawmap.member.application.AuthenticatedMember;
import com.pawmap.place.application.PlaceSubmissionService;
import com.pawmap.review.application.ReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 회원 장소 제보 (openapi.yaml 의 /api/place-submissions). 로그인 필요.
 */
@RestController
@RequestMapping("/api/place-submissions")
class PlaceSubmissionController {

	private final PlaceSubmissionService submissionService;

	private final ReviewService reviewService;

	PlaceSubmissionController(PlaceSubmissionService submissionService, ReviewService reviewService) {
		this.submissionService = submissionService;
		this.reviewService = reviewService;
	}

	@GetMapping("/nearby")
	List<SubmissionCandidateResponse> nearby(@RequestParam double lat, @RequestParam double lng) {
		return submissionService.nearby(lat, lng).stream().map(SubmissionCandidateResponse::from).toList();
	}

	/**
	 * 리뷰는 장소를 만든 뒤 이벤트로 쓰므로, 리뷰 규칙을 먼저 확인해 리뷰가 틀렸는데 장소만 생기는 일을 막는다.
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	PlaceSubmissionResponse submit(@AuthenticationPrincipal AuthenticatedMember member,
			@Valid @RequestBody PlaceSubmissionRequest request) {
		reviewService.validate(request.toReviewCommand());
		return PlaceSubmissionResponse.from(submissionService.submit(member.memberId(), request.toCommand()));
	}

}
