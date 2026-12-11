package com.pawmap.review.application;

/**
 * 회원이 이미 이 장소에 리뷰를 썼을 때 (1인 1리뷰).
 */
public class DuplicateReviewException extends RuntimeException {

	public DuplicateReviewException(long placeId, long memberId) {
		super("이미 리뷰를 쓴 장소입니다: place=" + placeId + ", member=" + memberId);
	}

}
