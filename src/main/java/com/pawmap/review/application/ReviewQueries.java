package com.pawmap.review.application;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 리뷰 조회 전용 포트 (CQRS 라이트). 애그리거트를 거치지 않고 읽기 모델을 바로 만든다. 구현은 infrastructure.
 */
public interface ReviewQueries {

	/** 최신순(created_at, id 내림차순) 한 페이지. */
	List<ReviewRow> page(long placeId, int page, int size);

	long count(long placeId);

	/** 장소별 집계. 리뷰가 없는 장소는 키가 없다. */
	Map<Long, ReviewSummaryResult> summaries(Set<Long> placeIds);

}
