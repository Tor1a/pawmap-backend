package com.pawmap.member.application;

/**
 * redirectUri가 허용 목록에 없다.
 */
public class InvalidRedirectUriException extends RuntimeException {

	public InvalidRedirectUriException(String message) {
		super(message);
	}

}
