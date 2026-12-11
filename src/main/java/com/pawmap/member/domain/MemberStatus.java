package com.pawmap.member.domain;

/**
 * 회원 상태. 정지된 회원은 로그인·토큰 갱신이 거부된다.
 */
public enum MemberStatus {
	ACTIVE, SUSPENDED
}
