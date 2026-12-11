package com.pawmap.place.application;

/**
 * 제보 입력(이름·카테고리·위치·반려동물·동반 구역)이 규칙에 맞지 않는다 (400).
 */
public class InvalidSubmissionException extends RuntimeException {

	public InvalidSubmissionException(String message) {
		super(message);
	}

}
