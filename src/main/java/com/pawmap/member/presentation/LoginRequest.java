package com.pawmap.member.presentation;

import jakarta.validation.constraints.NotBlank;

/**
 * 소셜 로그인 요청. {@code code}는 한 번 쓰는 값이라 {@code toString}에서 가린다.
 *
 * @param state 네이버만 필수
 */
record LoginRequest(@NotBlank String code, @NotBlank String redirectUri, String state) {

	@Override
	public String toString() {
		return "LoginRequest[redirectUri=" + redirectUri + "]";
	}

}
