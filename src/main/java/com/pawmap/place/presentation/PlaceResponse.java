package com.pawmap.place.presentation;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmap.place.application.PlaceResult;

/**
 * openapi.yaml 의 Place 스키마.
 * <p>
 * address, kakaoPlaceId 는 선택 속성이지만 null 은 허용되지 않으므로, 값이 없으면 키 자체를 생략한다.
 */
record PlaceResponse(long id, String name, String category,
		@JsonInclude(JsonInclude.Include.NON_NULL) String address, double lat, double lng,
		List<String> allowedPets, boolean petDedicated, String sizeAllowance, String extraFeeStatus,
		List<PetPolicyResponse> petPolicies, @JsonInclude(JsonInclude.Include.NON_NULL) String kakaoPlaceId,
		PlaceReviewSummaryResponse reviewSummary, boolean userSubmitted) {

	static PlaceResponse from(PlaceResult result, PlaceReviewSummaryResponse reviewSummary) {
		return new PlaceResponse(result.id(), result.name(), result.category(), result.address(), result.lat(),
				result.lng(), result.allowedPets(), result.petDedicated(), result.sizeAllowance(),
				result.extraFeeStatus(), result.petPolicies().stream().map(PetPolicyResponse::from).toList(), result.kakaoPlaceId(),
				reviewSummary, result.userSubmitted());
	}

}
