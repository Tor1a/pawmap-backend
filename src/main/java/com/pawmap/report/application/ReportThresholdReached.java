package com.pawmap.report.application;

/**
 * 한 대상의 신고가 숨김 조건({@code ReportHidingPolicy})을 채웠다. 장소·리뷰 컨텍스트가 받아 대상을 숨긴다. 임계값을 넘은 뒤
 * 다시 와도 숨김은 멱등이라 무해하다.
 * @param targetType {@code PLACE}, {@code REVIEW}
 */
public record ReportThresholdReached(String targetType, long targetId) {

	public boolean isPlace() {
		return "PLACE".equals(targetType);
	}

	public boolean isReview() {
		return "REVIEW".equals(targetType);
	}

}
