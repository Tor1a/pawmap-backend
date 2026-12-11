package com.pawmap.member.presentation;

import com.pawmap.member.application.MemberSummaryResult;

record MemberSummaryResponse(long id, String nickname, String role) {

	static MemberSummaryResponse from(MemberSummaryResult result) {
		return new MemberSummaryResponse(result.id(), result.nickname(), result.role());
	}

}
