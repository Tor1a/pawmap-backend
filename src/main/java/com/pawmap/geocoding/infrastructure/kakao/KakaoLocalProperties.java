package com.pawmap.geocoding.infrastructure.kakao;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 로컬 REST API 설정. restApiKey는 지도용 JavaScript 키가 아니라 REST API 키다.
 */
@ConfigurationProperties("pawmap.kakao")
public record KakaoLocalProperties(String restApiKey, String baseUrl) {

	@Override
	public String toString() {
		return "KakaoLocalProperties[baseUrl=" + baseUrl + "]";
	}
}
