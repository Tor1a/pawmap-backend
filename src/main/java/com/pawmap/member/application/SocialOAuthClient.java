package com.pawmap.member.application;

import com.pawmap.member.domain.SocialProvider;

/**
 * 소셜 제공자(카카오·네이버)에 인가 코드를 넘겨 사용자 프로필을 받아 오는 포트.
 */
public interface SocialOAuthClient {

	SocialProvider provider();

	/**
	 * 앱 키가 설정되어 로그인에 쓸 수 있는지.
	 */
	boolean isAvailable();

	/**
	 * @param stateOrNull 네이버만 쓴다 (필수)
	 * @throws SocialLoginFailedException 코드가 잘못되었거나 만료되었을 때
	 * @throws SocialLoginUnavailableException 제공자에 닿지 못하거나 제공자 장애일 때
	 */
	SocialProfile fetchProfile(String code, String redirectUri, String stateOrNull);

}
