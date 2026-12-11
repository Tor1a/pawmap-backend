package com.pawmap.review.application;

import com.pawmap.common.exception.NotFoundException;

public class ReviewPlaceNotFoundException extends NotFoundException {

	public ReviewPlaceNotFoundException(long placeId) {
		super("장소를 찾을 수 없습니다: " + placeId);
	}

}
