package com.pawmap.review.presentation;

import com.pawmap.place.application.PlaceSubmitted;
import com.pawmap.review.application.ReviewCommand;
import com.pawmap.review.application.ReviewService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 장소 제보가 커밋되면 제보자의 리뷰를 쓴다. 외부(다른 컨텍스트) 입력을 받는 어댑터라 presentation 에 둔다.
 * 실패는 로그만 남긴다(재시도는 첫 버전 범위 밖).
 */
@Component
class PlaceSubmittedListener {

	private static final Logger log = LoggerFactory.getLogger(PlaceSubmittedListener.class);

	private final ReviewService reviewService;

	PlaceSubmittedListener(ReviewService reviewService) {
		this.reviewService = reviewService;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void on(PlaceSubmitted event) {
		var review = event.review();
		try {
			reviewService.writeForSubmission(event.memberId(), event.placeId(), new ReviewCommand(review.pets(),
					review.sizes(), review.visitedArea(), review.revisit(), review.comment()));
		}
		catch (RuntimeException e) {
			log.warn("제보 리뷰를 쓰지 못했습니다: placeId={}, memberId={}", event.placeId(), event.memberId(), e);
		}
	}

}
