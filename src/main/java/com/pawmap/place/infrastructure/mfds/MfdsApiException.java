package com.pawmap.place.infrastructure.mfds;

/** 식약처 호출 전체를 멈춰야 하는 오류(인증·한도·권한·목록 형식 변경). 메시지에 인증키·전체 URL을 넣지 않는다. */
public class MfdsApiException extends RuntimeException {

	public MfdsApiException(String message) {
		super(message);
	}
}
