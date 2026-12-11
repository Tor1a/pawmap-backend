package com.pawmap.report.domain;

/**
 * 이 회원이 이 대상을 이미 신고했다 (저장소의 유일 제약으로 드러난 경우).
 */
public class ReportAlreadyExistsException extends RuntimeException {

	public ReportAlreadyExistsException() {
		super("이미 신고한 대상입니다");
	}

}
