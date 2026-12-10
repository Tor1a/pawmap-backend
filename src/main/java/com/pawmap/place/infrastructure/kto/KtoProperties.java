package com.pawmap.place.infrastructure.kto;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 한국관광공사 반려동물 동반여행 서비스(KorPetTourService2) 설정. serviceKey는 data.go.kr의 Encoding 키(이미 URL 인코딩된 값)를 그대로 쓴다.
 * pawmap.kto.import.* 설정은 가져오기 스케줄이 따로 읽으므로 여기서는 바인딩하지 않는다.
 */
@ConfigurationProperties("pawmap.kto")
public record KtoProperties(String serviceKey, String baseUrl) {

	@Override
	public String toString() {
		return "KtoProperties[baseUrl=" + baseUrl + "]";
	}
}
