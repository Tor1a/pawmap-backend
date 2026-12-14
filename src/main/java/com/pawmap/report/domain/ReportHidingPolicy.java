package com.pawmap.report.domain;

/**
 * 신고가 쌓인 대상을 숨길지 정하는 도메인 서비스. 여러 신고(애그리거트)에 걸친 규칙이라 신고 하나에 두지 않는다.
 * <p>
 * 한 회원은 한 대상을 한 번만 신고하므로 신고 수는 서로 다른 신고자 수와 같다.
 */
public class ReportHidingPolicy {

	/** 숨기는 신고 수 (서로 다른 회원) */
	public static final int THRESHOLD = 10;

	public boolean shouldHide(long reportCount) {
		return reportCount >= THRESHOLD;
	}

}
