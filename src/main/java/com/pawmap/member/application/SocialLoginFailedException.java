package com.pawmap.member.application;

/**
 * 인가 코드가 잘못되었거나 만료되어 제공자가 로그인을 거부했다.
 */
public class SocialLoginFailedException extends RuntimeException {

	public SocialLoginFailedException(String message) {
		super(message);
	}

}
