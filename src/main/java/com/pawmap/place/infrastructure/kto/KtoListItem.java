package com.pawmap.place.infrastructure.kto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * areaBasedList2 목록의 한 곳. 값은 모두 문자열로 온다 (mapx=경도, mapy=위도, modifiedtime=yyyyMMddHHmmss).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KtoListItem(String contentid, String title, String addr1, String addr2, String mapx, String mapy,
		String modifiedtime, String lclsSystm1, String lclsSystm2, String lclsSystm3) {
}
