package com.pawmap.place.infrastructure.kto;

/**
 * KTO API 호출 실패. 메시지와 원인에 인증키(요청 URL)를 넣지 않는다.
 */
public class KtoApiException extends RuntimeException {

	public KtoApiException(String message) {
		super(message);
	}
}
