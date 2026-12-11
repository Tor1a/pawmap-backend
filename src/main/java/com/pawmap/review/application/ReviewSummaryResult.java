package com.pawmap.review.application;

/**
 * 한 장소의 리뷰 집계. 리뷰 한 건이 DOG·CAT, 여러 크기를 함께 체크할 수 있으므로 항목별 합이 reviewCount 와 다를 수 있다.
 */
public record ReviewSummaryResult(long reviewCount, long dog, long cat, long small, long medium, long large,
		long indoor, long outdoorOnly, long partial, long revisitCount) {

	public static ReviewSummaryResult empty() {
		return new ReviewSummaryResult(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
	}

}
