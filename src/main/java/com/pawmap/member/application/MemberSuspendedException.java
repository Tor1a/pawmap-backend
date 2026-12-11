package com.pawmap.member.application;

/**
 * 정지된 회원은 로그인할 수 없다.
 */
public class MemberSuspendedException extends RuntimeException {

	public MemberSuspendedException(String message) {
		super(message);
	}

}
