package com.pawmap.geocoding.presentation;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearchUnavailableException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 위치 검색 컨트롤러에만 적용한다. 다른 컨트롤러의 IllegalArgumentException 처리에는 영향을 주지 않는다.
 * detail에는 API 키나 외부 응답이 섞이지 않도록 고정 문구만 쓴다.
 */
@RestControllerAdvice(assignableTypes = LocationController.class)
class LocationSearchExceptionHandler {

	@ExceptionHandler(IllegalArgumentException.class)
	ProblemDetail handleInvalidKeyword(IllegalArgumentException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(LocationSearchFailedException.class)
	ProblemDetail handleFailed(LocationSearchFailedException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "지명 검색 서비스에 연결하지 못했습니다");
	}

	@ExceptionHandler(LocationSearchUnavailableException.class)
	ProblemDetail handleUnavailable(LocationSearchUnavailableException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "지명 검색이 설정되지 않았습니다");
	}

}
