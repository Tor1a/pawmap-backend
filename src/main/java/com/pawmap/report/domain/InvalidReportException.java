package com.pawmap.report.domain;

/**
 * 신고 입력이 규칙에 맞지 않는다 (400).
 */
public class InvalidReportException extends RuntimeException {

	public InvalidReportException(String message) {
		super(message);
	}

}
