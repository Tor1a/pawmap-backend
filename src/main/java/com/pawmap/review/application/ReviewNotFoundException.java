package com.pawmap.review.application;

import com.pawmap.common.exception.NotFoundException;

public class ReviewNotFoundException extends NotFoundException {

	public ReviewNotFoundException(long reviewId) {
		super("리뷰를 찾을 수 없습니다: " + reviewId);
	}

}
