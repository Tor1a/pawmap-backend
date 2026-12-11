package com.pawmap.report.application;

/**
 * 이미 신고한 대상이다 (409).
 */
public class DuplicateReportException extends RuntimeException {

	public DuplicateReportException() {
		super("이미 신고한 대상입니다");
	}

}
