package com.pawmap.report.application;

/**
 * 자기가 제보한 장소나 쓴 리뷰는 신고할 수 없다 (403).
 */
public class SelfReportException extends RuntimeException {

	public SelfReportException() {
		super("내가 제보한 장소나 쓴 리뷰는 신고할 수 없습니다");
	}

}
