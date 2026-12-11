package com.pawmap.member.application;

/**
 * 소셜 로그인 요청. {@code code}는 한 번 쓰는 값이라 {@code toString}에서 가린다.
 *
 * @param provider 제공자 이름 ({@code kakao}, {@code naver}, 대소문자 무시). 모르는 값이면
 * {@link UnsupportedSocialProviderException}
 * @param state 네이버만 필수
 */
public record LoginCommand(String provider, String code, String redirectUri, String state) {

	@Override
	public String toString() {
		return "LoginCommand[provider=" + provider + ", redirectUri=" + redirectUri + "]";
	}

}
