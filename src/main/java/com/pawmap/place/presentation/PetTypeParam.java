package com.pawmap.place.presentation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * openapi.yaml 의 PetType.
 */
enum PetTypeParam {

	DOG, CAT;

	/**
	 * 쿼리 파라미터 값을 변환한다. 파라미터를 생략하면({@code null}) 필터 없음.
	 * <p>
	 * enum 으로 바로 바인딩하면 Spring 이 빈 값({@code petType=})을 null 로 바꿔 '필터 없음'이 되므로, 문자열로 받아 여기서
	 * 직접 변환한다. 빈 값·정의되지 않은 값은 400 이다.
	 */
	static PetTypeParam parse(String raw) {
		if (raw == null) {
			return null;
		}
		try {
			return valueOf(raw);
		}
		catch (IllegalArgumentException ex) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "petType은 DOG, CAT 중 하나여야 합니다: '" + raw + "'");
		}
	}

}
