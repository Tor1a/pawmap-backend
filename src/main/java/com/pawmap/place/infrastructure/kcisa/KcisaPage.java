package com.pawmap.place.infrastructure.kcisa;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * odcloud 응답 한 페이지. 필드가 빠진 응답을 알아볼 수 있게 래퍼 타입을 쓴다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KcisaPage(Integer page, Integer perPage, Integer totalCount, Integer currentCount,
		List<KcisaFacilityRow> data) {
}
