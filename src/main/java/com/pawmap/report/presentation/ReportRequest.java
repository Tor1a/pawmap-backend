package com.pawmap.report.presentation;

import com.pawmap.report.application.ReportCommand;
import jakarta.validation.constraints.NotNull;

/**
 * openapi.yaml 의 ReportRequest. 값의 규칙은 서비스·도메인이 검증한다 (모두 400).
 */
record ReportRequest(String targetType, @NotNull Long targetId, String reason, String memo) {

	ReportCommand toCommand() {
		return new ReportCommand(targetType, targetId, reason, memo);
	}

}
