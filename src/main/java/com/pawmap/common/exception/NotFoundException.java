package com.pawmap.common.exception;

/**
 * 요청한 리소스가 없을 때. presentation 계층에서 404로 변환된다.
 */
public abstract class NotFoundException extends RuntimeException {

	protected NotFoundException(String message) {
		super(message);
	}

}
