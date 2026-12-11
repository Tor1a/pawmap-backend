package com.pawmap.member.application;

import java.time.Duration;
import java.time.Instant;

import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;

/**
 * 액세스 토큰(JWT) 발급 포트.
 */
public interface TokenIssuer {

	/** 액세스 토큰 유효 시간. */
	Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);

	/**
	 * 클레임 {@code sub}(회원 ID), {@code role}, {@code gen}(회원 토큰 세대), {@code jti}(UUID), {@code iat}={@code now},
	 * {@code exp}={@code now}+{@link #ACCESS_TOKEN_TTL} 인 서명된 JWT를 만든다.
	 */
	String issueAccessToken(MemberId memberId, MemberRole role, long generation, Instant now);

}
