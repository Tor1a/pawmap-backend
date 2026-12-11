package com.pawmap.place.presentation;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.KakaoPlaceLinkService;
import com.pawmap.place.application.PlaceImportService;

/**
 * 기동이 끝났을 때 출처(KCISA, KTO, MFDS)마다 그 출처의 근거가 하나도 없으면 가져오기를 한 번 실행하고, 이어서 아직 확인하지 않은 장소를 카카오 장소와 연결한다.
 * 기동을 막지 않도록 별도 스레드에서 돌린다.
 */
@Component
class PlaceImportStartupListener {

	private static final Logger log = LoggerFactory.getLogger(PlaceImportStartupListener.class);

	private final PlaceImportService placeImportService;

	private final KakaoPlaceLinkService kakaoPlaceLinkService;

	private final TaskExecutor taskExecutor;

	private final boolean kcisaEnabled;

	private final boolean ktoEnabled;

	private final boolean mfdsEnabled;

	PlaceImportStartupListener(PlaceImportService placeImportService, KakaoPlaceLinkService kakaoPlaceLinkService,
			@Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor,
			@Value("${pawmap.kcisa.import.enabled:true}") boolean kcisaEnabled,
			@Value("${pawmap.kto.import.enabled:true}") boolean ktoEnabled,
			@Value("${pawmap.mfds.import.enabled:true}") boolean mfdsEnabled) {
		this.kcisaEnabled = kcisaEnabled;
		this.ktoEnabled = ktoEnabled;
		this.mfdsEnabled = mfdsEnabled;
		this.placeImportService = placeImportService;
		this.kakaoPlaceLinkService = kakaoPlaceLinkService;
		this.taskExecutor = taskExecutor;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onApplicationReady() {
		if (!kcisaEnabled && !ktoEnabled && !mfdsEnabled) {
			return;
		}
		taskExecutor.execute(() -> {
			if (kcisaEnabled) {
				importIfNoEvidence("KCISA", placeImportService::runInitialKcisaImportIfNoEvidence);
			}
			if (ktoEnabled) {
				importIfNoEvidence("KTO", placeImportService::runInitialKtoImportIfNoEvidence);
			}
			if (mfdsEnabled) {
				importIfNoEvidence("MFDS", placeImportService::runInitialMfdsImportIfNoEvidence);
			}
			// 이미 있는 장소도 기동 때 연결한다
			try {
				kakaoPlaceLinkService.linkUnchecked();
			}
			catch (RuntimeException e) {
				log.error("기동 카카오 장소 연결 실패: {}", e.getClass().getSimpleName());
			}
		});
	}

	private void importIfNoEvidence(String source, Supplier<?> importRun) {
		try {
			importRun.get();
		}
		catch (RuntimeException e) {
			log.error("{} 첫 기동 가져오기 실패", source, e);
		}
	}

}
