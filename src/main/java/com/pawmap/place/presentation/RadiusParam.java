package com.pawmap.place.presentation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * openapi.yaml 의 radius 쿼리 파라미터 (미터, 1 ~ 2147483647, 기본값 3000).
 */
final class RadiusParam {

	private static final int DEFAULT_METERS = 3000;

	private RadiusParam() {
	}

	/**
	 * 쿼리 파라미터 값을 변환한다. 파라미터를 생략하면({@code null}) 기본값을 쓴다.
	 * <p>
	 * {@code @RequestParam(defaultValue)} 는 빈 값({@code radius=})에도 기본값을 적용하므로, 문자열로 받아 여기서 직접
	 * 변환한다. 빈 값·정수가 아닌 값·범위를 벗어난 값은 400 이다.
	 */
	static int parse(String raw) {
		if (raw == null) {
			return DEFAULT_METERS;
		}
		try {
			int meters = Integer.parseInt(raw);
			if (meters > 0) {
				return meters;
			}
		}
		catch (NumberFormatException ex) {
			// 아래에서 범위 위반과 같은 400 으로 처리한다
		}
		throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "radius는 1 이상 2147483647 이하의 정수여야 합니다: '" + raw + "'");
	}

}
