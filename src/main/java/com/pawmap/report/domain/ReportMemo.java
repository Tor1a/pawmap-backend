package com.pawmap.report.domain;

import java.util.Optional;

/**
 * 신고 메모. 연속 공백을 하나로 줄이고 앞뒤를 정리한 200자 이하 문자열.
 */
public record ReportMemo(String value) {

	public static final int MAX_LENGTH = 200;

	public ReportMemo {
		if (value == null || value.isBlank()) {
			throw new InvalidReportException("메모는 비어 있을 수 없습니다");
		}
		value = value.strip().replaceAll("\\s+", " ");
		if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
			throw new InvalidReportException("메모는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

	/** null 이거나 공백뿐이면 empty. */
	public static Optional<ReportMemo> of(String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		return Optional.of(new ReportMemo(raw));
	}

}
