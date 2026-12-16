package com.pawmap.place.presentation;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmap.place.application.PetPolicyResult;

/**
 * openapi.yaml 의 PetPolicy 스키마.
 * <p>
 * sizeLimit, conditions, extraFee 는 원문에서 앞뒤 공백만 제거한 값이다. 선택 속성이지만 null 은 허용되지 않으므로, 값이
 * 없으면 키 자체를 생략한다.
 */
record PetPolicyResponse(String source, String sourceName, String scope, List<String> allowedPets,
		@JsonInclude(JsonInclude.Include.NON_NULL) String sizeLimit,
		@JsonInclude(JsonInclude.Include.NON_NULL) String conditions,
		@JsonInclude(JsonInclude.Include.NON_NULL) String extraFee, LocalDate verifiedOn, boolean decidesSize,
		boolean decidesExtraFee) {

	static PetPolicyResponse from(PetPolicyResult result) {
		return new PetPolicyResponse(result.source(), sourceName(result.source()), result.scope(),
				result.allowedPets(), result.sizeLimit(), result.conditions(), result.extraFee(),
				result.verifiedOn(), result.decidesSize(), result.decidesExtraFee());
	}

	/**
	 * 출처 표시 이름. 공공데이터 이용 조건(출처 표시)을 화면에서 지키기 위해 응답에 함께 싣는다.
	 */
	private static String sourceName(String source) {
		return switch (source) {
			case "KTO" -> "한국관광공사";
			case "KCISA" -> "한국문화정보원";
			case "MFDS" -> "식품의약품안전처";
			case "USER" -> "사용자 제보";
			default -> throw new IllegalStateException("표시 이름이 정의되지 않은 출처: " + source);
		};
	}

}
