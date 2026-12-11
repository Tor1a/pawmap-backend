package com.pawmap.review.application;

/**
 * 남이 쓴 리뷰를 수정·삭제하려 할 때.
 */
public class NotReviewAuthorException extends RuntimeException {

	public NotReviewAuthorException(long reviewId, long memberId) {
		super("리뷰 작성자가 아닙니다: review=" + reviewId + ", member=" + memberId);
	}

}
