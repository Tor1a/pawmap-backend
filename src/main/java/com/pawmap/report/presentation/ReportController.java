package com.pawmap.report.presentation;

import com.pawmap.member.application.AuthenticatedMember;
import com.pawmap.report.application.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 장소·리뷰 신고 (openapi.yaml 의 POST /api/reports). 로그인 필요.
 */
@RestController
class ReportController {

	private final ReportService reportService;

	ReportController(ReportService reportService) {
		this.reportService = reportService;
	}

	@PostMapping("/api/reports")
	@ResponseStatus(HttpStatus.CREATED)
	void report(@AuthenticationPrincipal AuthenticatedMember member, @Valid @RequestBody ReportRequest request) {
		reportService.report(member.memberId(), request.toCommand());
	}

}
