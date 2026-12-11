package com.pawmap.member.application;

/**
 * 로그인·갱신으로 발급한 토큰 한 쌍과 토큰 주인 요약.
 * <p>
 * 리프레시 토큰 원문은 쿠키로만 내보내야 하므로 {@code toString} 에서 가린다.
 *
 * @param accessToken JWT 액세스 토큰
 * @param expiresInSeconds 액세스 토큰 유효 시간(초)
 * @param refreshToken 리프레시 토큰 원문
 * @param member 토큰 주인 (발급 전에 읽은 값 — 응답을 만들려고 다시 조회하지 않는다)
 */
public record IssuedTokens(String accessToken, long expiresInSeconds, String refreshToken, MemberSummaryResult member) {

	@Override
	public String toString() {
		return "IssuedTokens[expiresInSeconds=" + expiresInSeconds + ", member=" + member + "]";
	}

}
