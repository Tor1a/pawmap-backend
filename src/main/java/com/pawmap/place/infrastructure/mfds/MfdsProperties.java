package com.pawmap.place.infrastructure.mfds;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 설정. apiKey는 식품안전나라 인증키로 요청 URL 경로에 들어간다.
 * pawmap.mfds.import.* 설정은 가져오기 스케줄이 따로 읽으므로 여기서는 바인딩하지 않는다.
 *
 * @param listUrl 반려동물 동반 음식점 엑셀 다운로드 주소
 * @param lookupBudget 한 번의 가져오기에서 I1200 조회에 쓸 수 있는 최대 시간
 * @param lookupsPerRun 한 번의 가져오기에서 I1200을 부를 수 있는 최대 횟수 (I1200 시간당 100회 한도 대응)
 */
@ConfigurationProperties("pawmap.mfds")
public record MfdsProperties(String apiKey, String baseUrl, String listUrl, Duration lookupBudget, int lookupsPerRun) {

	@Override
	public String toString() {
		return "MfdsProperties[baseUrl=" + baseUrl + ", listUrl=" + listUrl + ", lookupBudget=" + lookupBudget + ", lookupsPerRun=" + lookupsPerRun + "]";
	}
}
