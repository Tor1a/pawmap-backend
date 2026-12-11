package com.pawmap.place.infrastructure.mfds;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 식약처 I1200(인허가 업소) 한 행. 좌표는 문자열로 오며 SITE_X=경도, SITE_Y=위도(WGS84)다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MfdsBusiness(@JsonProperty("LCNS_NO") String licenseNo, @JsonProperty("BSSH_NM") String name,
		@JsonProperty("INDUTY_NM") String industry, @JsonProperty("LOCP_ADDR") String address,
		@JsonProperty("SITE_X") String siteX, @JsonProperty("SITE_Y") String siteY,
		@JsonProperty("PET_OUTIN_YN") String petOutinYn, @JsonProperty("CLSBIZ_DT") String closedOn,
		@JsonProperty("LAST_UPDT_DTM") String lastUpdated) {
}
