package com.pawmap.place.presentation;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.KakaoPlaceLinkService;
import com.pawmap.place.application.PlaceImportService;

/**
 * 주기적으로 출처(KCISA, KTO, MFDS)별 반려동물 장소 데이터를 가져오고, 이어서 아직 확인하지 않은 장소를 카카오 장소와 연결한다. 애플리케이션
 * 서비스만 호출한다.
 */
@Component
class PlaceImportScheduler {

	private static final Logger log = LoggerFactory.getLogger(PlaceImportScheduler.class);

	private final PlaceImportService placeImportService;

	private final KakaoPlaceLinkService kakaoPlaceLinkService;

	private final boolean kcisaEnabled;

	private final boolean ktoEnabled;

	private final boolean mfdsEnabled;

	PlaceImportScheduler(PlaceImportService placeImportService, KakaoPlaceLinkService kakaoPlaceLinkService,
			@Value("${pawmap.kcisa.import.enabled:true}") boolean kcisaEnabled,
			@Value("${pawmap.kto.import.enabled:true}") boolean ktoEnabled,
			@Value("${pawmap.mfds.import.enabled:true}") boolean mfdsEnabled) {
		this.placeImportService = placeImportService;
		this.kakaoPlaceLinkService = kakaoPlaceLinkService;
		this.kcisaEnabled = kcisaEnabled;
		this.ktoEnabled = ktoEnabled;
		this.mfdsEnabled = mfdsEnabled;
	}

	@Scheduled(cron = "${pawmap.kcisa.import.cron}", zone = "Asia/Seoul")
	void importKcisa() {
		if (kcisaEnabled) {
			importAndLink("KCISA", placeImportService::runScheduledKcisaImport);
		}
	}

	@Scheduled(cron = "${pawmap.kto.import.cron}", zone = "Asia/Seoul")
	void importKto() {
		if (ktoEnabled) {
			importAndLink("KTO", placeImportService::runScheduledKtoImport);
		}
	}

	/** 매시간 실행한다. I1200 조회 한도가 시간 단위라 새 업소를 시간마다 나눠 조회한다. */
	@Scheduled(cron = "${pawmap.mfds.import.cron}", zone = "Asia/Seoul")
	void importMfds() {
		if (mfdsEnabled) {
			importAndLink("MFDS", placeImportService::runScheduledMfdsImport);
		}
	}

	private void importAndLink(String source, Supplier<?> importRun) {
		try {
			importRun.get();
		}
		catch (RuntimeException e) {
			log.error("{} 정기 가져오기 실패", source, e);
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
