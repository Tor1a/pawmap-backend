package com.pawmap.place.presentation;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.PlaceImportService;

/**
 * 주기적으로 KCISA 반려동물 장소 데이터를 가져온다. 애플리케이션 서비스만 호출한다.
 */
@Component
@ConditionalOnProperty(name = "pawmap.kcisa.import.enabled", havingValue = "true", matchIfMissing = true)
class PlaceImportScheduler {

	private final PlaceImportService placeImportService;

	PlaceImportScheduler(PlaceImportService placeImportService) {
		this.placeImportService = placeImportService;
	}

	@Scheduled(cron = "${pawmap.kcisa.import.cron}", zone = "Asia/Seoul")
	void importKcisa() {
		placeImportService.runScheduledKcisaImport();
	}

}
