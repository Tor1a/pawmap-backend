package com.pawmap.member.application;

/**
 * 지원하지 않는 소셜 로그인 제공자.
 */
public class UnsupportedSocialProviderException extends RuntimeException {

	public UnsupportedSocialProviderException(String message) {
		super(message);
	}

}
