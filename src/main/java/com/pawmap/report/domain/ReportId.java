package com.pawmap.report.domain;

public record ReportId(long value) {

	public ReportId {
		if (value <= 0) {
			throw new InvalidReportException("ReportId 는 양수여야 합니다: " + value);
		}
	}

}
