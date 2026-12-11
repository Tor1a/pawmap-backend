package com.pawmap.member.application;

import java.time.Instant;
import java.util.Optional;

/**
 * 액세스 토큰 원문에서 로그아웃에 필요한 클레임을 읽는 포트. 서명·만료만 확인하고 무효 목록은 보지 않는다.
 */
public interface AccessTokenReader {

	/**
	 * @return 서명이 맞고 만료되지 않았으면 클레임, 아니면(위조·만료·형식 오류) 빈 값
	 */
	Optional<AccessTokenClaims> read(String accessToken);

	/**
	 * @param jti 토큰 ID
	 * @param expiresAt 토큰 만료 시각
	 */
	record AccessTokenClaims(String jti, Instant expiresAt) {
	}

}
