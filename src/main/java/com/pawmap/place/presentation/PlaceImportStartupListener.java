package com.pawmap.place.presentation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

import com.pawmap.place.application.KakaoPlaceLinkService;
import com.pawmap.place.application.PlaceImportService;

/**
 * 기동이 끝났을 때 장소가 하나도 없으면 가져오기를 한 번 실행하고, 이어서 아직 확인하지 않은 장소를 카카오 장소와 연결한다.
 * 기동을 막지 않도록 별도 스레드에서 돌린다.
 */
@Component
@ConditionalOnProperty(name = "pawmap.kcisa.import.enabled", havingValue = "true", matchIfMissing = true)
class PlaceImportStartupListener {

	private static final Logger log = LoggerFactory.getLogger(PlaceImportStartupListener.class);

	private final PlaceImportService placeImportService;

	private final KakaoPlaceLinkService kakaoPlaceLinkService;

	private final TaskExecutor taskExecutor;

	PlaceImportStartupListener(PlaceImportService placeImportService, KakaoPlaceLinkService kakaoPlaceLinkService,
			@Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor) {
		this.placeImportService = placeImportService;
		this.kakaoPlaceLinkService = kakaoPlaceLinkService;
		this.taskExecutor = taskExecutor;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onApplicationReady() {
		taskExecutor.execute(() -> {
			try {
				placeImportService.runInitialKcisaImportIfEmpty();
			}
			catch (RuntimeException e) {
				log.error("첫 기동 가져오기 실패", e);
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

}
