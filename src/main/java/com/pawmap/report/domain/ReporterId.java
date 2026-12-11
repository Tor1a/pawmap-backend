package com.pawmap.report.domain;

/**
 * 신고한 회원 ID (member 컨텍스트의 회원을 ID 로만 가리킨다).
 */
public record ReporterId(long value) {

	public ReporterId {
		if (value <= 0) {
			throw new InvalidReportException("신고자 ID 는 양수여야 합니다: " + value);
		}
	}

}
