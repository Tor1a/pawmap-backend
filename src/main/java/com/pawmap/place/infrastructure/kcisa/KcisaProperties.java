package com.pawmap.place.infrastructure.kcisa;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 한국문화정보원 odcloud API 설정. serviceKey는 data.go.kr의 Encoding 키(이미 URL 인코딩된 값)를 그대로 쓴다.
 */
@ConfigurationProperties("pawmap.kcisa")
public record KcisaProperties(String serviceKey, String baseUrl, String path, int pageSize) {

	@Override
	public String toString() {
		return "KcisaProperties[baseUrl=" + baseUrl + ", path=" + path + ", pageSize=" + pageSize + "]";
	}
}
