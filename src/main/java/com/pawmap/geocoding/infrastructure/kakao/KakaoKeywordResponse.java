package com.pawmap.geocoding.infrastructure.kakao;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 카카오 로컬 키워드 검색 응답. 값은 모두 문자열로 온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record KakaoKeywordResponse(List<Document> documents) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Document(String id, @JsonProperty("place_name") String placeName,
			@JsonProperty("road_address_name") String roadAddressName,
			@JsonProperty("address_name") String addressName, String x, String y,
			@JsonProperty("category_group_code") String categoryGroupCode,
			@JsonProperty("category_name") String categoryName) {
	}
}
