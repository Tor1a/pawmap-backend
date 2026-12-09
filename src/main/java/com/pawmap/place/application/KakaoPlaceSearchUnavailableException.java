package com.pawmap.place.application;

/**
 * 카카오 장소 검색 서비스 자체를 쓸 수 없다(장애·인증 오류·할당량 초과·설정 없음 등). 장소 하나의 문제가 아니라서 다른 장소를 검색해도
 * 실패할 가능성이 높다. 메시지에는 인증키나 외부 응답 본문을 넣지 않는다.
 */
public class KakaoPlaceSearchUnavailableException extends RuntimeException {

	public KakaoPlaceSearchUnavailableException(String message) {
		super(message);
	}

}
