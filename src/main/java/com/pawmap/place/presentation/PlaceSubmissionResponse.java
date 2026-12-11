package com.pawmap.place.presentation;

import com.pawmap.place.application.PlaceSubmissionResult;

/**
 * openapi.yaml 의 PlaceSubmissionResult.
 */
record PlaceSubmissionResponse(long placeId, boolean linkedToExisting) {

	static PlaceSubmissionResponse from(PlaceSubmissionResult result) {
		return new PlaceSubmissionResponse(result.placeId(), result.linkedToExisting());
	}

}
