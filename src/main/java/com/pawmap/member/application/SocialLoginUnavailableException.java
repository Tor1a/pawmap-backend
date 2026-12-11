package com.pawmap.member.application;

/**
 * 이 제공자로 지금은 로그인할 수 없다 (앱 키 미설정, 제공자 장애·연결 실패).
 */
public class SocialLoginUnavailableException extends RuntimeException {

	public SocialLoginUnavailableException(String message) {
		super(message);
	}

}
