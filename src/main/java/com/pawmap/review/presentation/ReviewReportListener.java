package com.pawmap.review.presentation;

import com.pawmap.report.application.ReportThresholdReached;
import com.pawmap.review.application.ReviewService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 리뷰 신고가 쌓이면 리뷰를 숨긴다. 다른 컨텍스트(신고)의 입력을 받는 어댑터라 presentation 에 둔다. 실패는 로그만 남긴다.
 */
@Component
class ReviewReportListener {

	private static final Logger log = LoggerFactory.getLogger(ReviewReportListener.class);

	private final ReviewService reviewService;

	ReviewReportListener(ReviewService reviewService) {
		this.reviewService = reviewService;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void on(ReportThresholdReached event) {
		if (!event.isReview()) {
			return;
		}
		try {
			reviewService.hide(event.targetId());
		}
		catch (RuntimeException e) {
			log.warn("신고가 쌓인 리뷰를 숨기지 못했습니다: reviewId={}", event.targetId(), e);
		}
	}

}
