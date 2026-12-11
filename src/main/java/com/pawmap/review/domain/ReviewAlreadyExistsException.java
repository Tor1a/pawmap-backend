package com.pawmap.review.domain;

/**
 * 같은 회원이 같은 장소에 이미 리뷰를 썼다 (한 회원·한 장소에 리뷰 하나). 저장소가 유일 제약 위반을 이 예외로 알린다.
 */
public class ReviewAlreadyExistsException extends RuntimeException {

	public ReviewAlreadyExistsException() {
		super("이 회원은 이 장소에 이미 리뷰를 썼습니다");
	}

}
