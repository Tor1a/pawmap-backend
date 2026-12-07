package com.pawmap.place.infrastructure.kcisa;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 한국문화정보원 반려동물 동반 가능 문화시설 API의 행 하나. 값은 모두 문자열로 온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KcisaFacilityRow(
		@JsonProperty("시설명") String name,
		@JsonProperty("카테고리3") String category,
		@JsonProperty("위도") String latitude,
		@JsonProperty("경도") String longitude,
		@JsonProperty("도로명주소") String roadAddress,
		@JsonProperty("지번주소") String lotAddress,
		@JsonProperty("기본 정보_장소설명") String description,
		@JsonProperty("반려동물 동반 가능정보") String accompany,
		@JsonProperty("반려동물 전용 정보") String dedicatedInfo,
		@JsonProperty("입장 가능 동물 크기") String sizeLimit,
		@JsonProperty("반려동물 제한사항") String restrictions,
		@JsonProperty("애견 동반 추가 요금") String extraFee,
		@JsonProperty("최종작성일") String writtenOn) {
}
