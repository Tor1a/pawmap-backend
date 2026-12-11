package com.pawmap.report.presentation;

import com.pawmap.report.application.DuplicateReportException;
import com.pawmap.report.application.SelfReportException;
import com.pawmap.report.domain.InvalidReportException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ReportExceptionHandler {

	@ExceptionHandler(InvalidReportException.class)
	ProblemDetail invalidReport(InvalidReportException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(SelfReportException.class)
	ProblemDetail selfReport(SelfReportException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
	}

	@ExceptionHandler(DuplicateReportException.class)
	ProblemDetail duplicateReport(DuplicateReportException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
	}

}
