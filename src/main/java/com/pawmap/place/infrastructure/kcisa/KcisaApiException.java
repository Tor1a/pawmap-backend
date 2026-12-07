package com.pawmap.place.infrastructure.kcisa;

/**
 * KCISA API 호출 실패. 메시지와 원인에 인증키(요청 URL)를 넣지 않는다.
 */
public class KcisaApiException extends RuntimeException {

	public KcisaApiException(String message) {
		super(message);
	}
}
