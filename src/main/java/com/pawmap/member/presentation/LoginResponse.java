package com.pawmap.member.presentation;

/**
 * 로그인·갱신 응답. 리프레시 토큰은 본문이 아니라 쿠키로만 준다. 액세스 토큰은 {@code toString}에서 가린다.
 *
 * @param expiresIn 액세스 토큰 유효 시간(초)
 */
record LoginResponse(String accessToken, long expiresIn, MemberSummaryResponse member) {

	@Override
	public String toString() {
		return "LoginResponse[expiresIn=" + expiresIn + ", member=" + member + "]";
	}

}
