package com.pawmap.review.presentation;

import com.pawmap.review.application.DuplicateReviewException;
import com.pawmap.review.application.NotReviewAuthorException;
import com.pawmap.review.domain.InvalidReviewException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 리뷰 예외 → ProblemDetail. 404(리뷰·장소 없음)는 전역 핸들러가 맡는다.
 */
@RestControllerAdvice
class ReviewExceptionHandler {

	/** 도메인 검증 문구는 사용자에게 보여 줄 수 있는 고정 문장이다 (입력값을 되돌려 주지 않는다). */
	@ExceptionHandler(InvalidReviewException.class)
	ProblemDetail handleInvalid(InvalidReviewException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(NotReviewAuthorException.class)
	ProblemDetail handleNotAuthor() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "내가 쓴 리뷰만 수정·삭제할 수 있습니다");
	}

	@ExceptionHandler(DuplicateReviewException.class)
	ProblemDetail handleDuplicate() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "이미 이 장소에 리뷰를 썼습니다");
	}

}
