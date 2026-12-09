package com.pawmap.geocoding.application;

/**
 * 외부 위치 검색 호출이 실패했다. 메시지에는 인증키나 외부 응답 본문을 넣지 않는다.
 * <p>
 * {@link #serviceUnavailable()} 가 참이면 검색 서비스 자체의 장애(연결·시간 초과, 5xx, 인증 오류, 할당량 초과, 빈·깨진 응답)라서
 * 다른 검색어로 다시 불러도 실패할 가능성이 높다. 거짓이면 이 검색 요청에만 해당하는 실패다.
 */
public class LocationSearchFailedException extends RuntimeException {

	private final boolean serviceUnavailable;

	/** 이 검색 요청에만 해당하는 실패 */
	public LocationSearchFailedException(String message) {
		this(message, false);
	}

	public LocationSearchFailedException(String message, boolean serviceUnavailable) {
		super(message);
		this.serviceUnavailable = serviceUnavailable;
	}

	public LocationSearchFailedException(String message, Throwable cause) {
		super(message, cause);
		this.serviceUnavailable = false;
	}

	/** 검색 서비스 자체의 장애인지 */
	public boolean serviceUnavailable() {
		return serviceUnavailable;
	}
}
