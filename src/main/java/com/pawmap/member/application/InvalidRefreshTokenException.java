package com.pawmap.member.application;

/**
 * 리프레시 토큰을 쓸 수 없다(없음·만료·폐기·재사용·정지 회원). 메시지에 토큰 값을 넣지 않는다.
 */
public class InvalidRefreshTokenException extends RuntimeException {

	public InvalidRefreshTokenException(String message) {
		super(message);
	}

}
