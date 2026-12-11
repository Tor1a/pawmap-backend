package com.pawmap.member.presentation;

import com.pawmap.member.application.AuthenticatedMember;
import com.pawmap.member.application.MemberQueryService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/members")
class MemberController {

	private final MemberQueryService memberQueryService;

	MemberController(MemberQueryService memberQueryService) {
		this.memberQueryService = memberQueryService;
	}

	@GetMapping("/me")
	MemberSummaryResponse me(@AuthenticationPrincipal AuthenticatedMember member) {
		return MemberSummaryResponse.from(memberQueryService.me(member.memberId()));
	}

}
