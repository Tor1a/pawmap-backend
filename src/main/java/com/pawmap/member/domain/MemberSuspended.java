package com.pawmap.member.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * 도메인 이벤트: 회원이 정지되었다. 이 시각 이전에 발급된 토큰은 모두 무효가 되어야 한다.
 */
public record MemberSuspended(MemberId memberId, Instant suspendedAt) {

	public MemberSuspended {
		Objects.requireNonNull(memberId, "memberId");
		Objects.requireNonNull(suspendedAt, "suspendedAt");
	}

}
