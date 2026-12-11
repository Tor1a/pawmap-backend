package com.pawmap.place.presentation;

import com.pawmap.place.application.PlaceModerationService;
import com.pawmap.report.application.ReportThresholdReached;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 장소 신고가 쌓이면 장소를 숨긴다. 다른 컨텍스트(신고)의 입력을 받는 어댑터라 presentation 에 둔다 — application 에
 * 두면 신고 → 장소(대상 확인)와 장소 → 신고(이벤트)가 순환한다. 실패는 로그만 남긴다.
 */
@Component
class PlaceReportListener {

	private static final Logger log = LoggerFactory.getLogger(PlaceReportListener.class);

	private final PlaceModerationService moderationService;

	PlaceReportListener(PlaceModerationService moderationService) {
		this.moderationService = moderationService;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void on(ReportThresholdReached event) {
		if (!event.isPlace()) {
			return;
		}
		try {
			moderationService.hide(event.targetId());
		}
		catch (RuntimeException e) {
			log.warn("신고가 쌓인 장소를 숨기지 못했습니다: placeId={}", event.targetId(), e);
		}
	}

}
