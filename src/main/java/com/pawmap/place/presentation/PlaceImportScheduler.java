package com.pawmap.place.presentation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.KakaoPlaceLinkService;
import com.pawmap.place.application.PlaceImportService;

/**
 * 주기적으로 KCISA 반려동물 장소 데이터를 가져오고, 이어서 아직 확인하지 않은 장소를 카카오 장소와 연결한다. 애플리케이션
 * 서비스만 호출한다.
 */
@Component
@ConditionalOnProperty(name = "pawmap.kcisa.import.enabled", havingValue = "true", matchIfMissing = true)
class PlaceImportScheduler {

	private static final Logger log = LoggerFactory.getLogger(PlaceImportScheduler.class);

	private final PlaceImportService placeImportService;

	private final KakaoPlaceLinkService kakaoPlaceLinkService;

	PlaceImportScheduler(PlaceImportService placeImportService, KakaoPlaceLinkService kakaoPlaceLinkService) {
		this.placeImportService = placeImportService;
		this.kakaoPlaceLinkService = kakaoPlaceLinkService;
	}

	@Scheduled(cron = "${pawmap.kcisa.import.cron}", zone = "Asia/Seoul")
	void importKcisa() {
		try {
			placeImportService.runScheduledKcisaImport();
		}
		catch (RuntimeException e) {
			log.error("정기 가져오기 실패", e);
		}
		// 가져오기가 실패해도 이미 있는 장소는 연결한다
		try {
			kakaoPlaceLinkService.linkUnchecked();
		}
		catch (RuntimeException e) {
			log.error("카카오 장소 연결 실패: {}", e.getClass().getSimpleName());
		}
	}

}
