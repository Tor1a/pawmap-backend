package com.pawmap.place.infrastructure.mfds;

/** 한 업소 조회만 실패한 오류(일시 오류·본문 파싱 실패). 메시지에 인증키·전체 URL을 넣지 않는다. */
public class MfdsLookupException extends RuntimeException {

	public MfdsLookupException(String message) {
		super(message);
	}
}
