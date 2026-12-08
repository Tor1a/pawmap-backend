package com.pawmap.geocoding.infrastructure.kakao;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 카카오 로컬 주소 검색 응답. 값은 모두 문자열로 온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record KakaoAddressResponse(List<Document> documents) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Document(@JsonProperty("address_name") String addressName, String x, String y) {
	}
}
