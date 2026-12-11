package com.pawmap.place.presentation;

import com.pawmap.place.application.InvalidSubmissionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class PlaceSubmissionExceptionHandler {

	@ExceptionHandler(InvalidSubmissionException.class)
	ProblemDetail invalidSubmission(InvalidSubmissionException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

}
