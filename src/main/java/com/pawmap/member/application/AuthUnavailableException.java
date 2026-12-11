package com.pawmap.member.application;

/**
 * 인증 저장소(Redis)에 닿지 못해 토큰을 처리할 수 없다.
 */
public class AuthUnavailableException extends RuntimeException {

	public AuthUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}

}
