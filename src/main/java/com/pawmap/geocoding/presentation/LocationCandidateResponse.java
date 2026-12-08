package com.pawmap.geocoding.presentation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmap.geocoding.application.LocationCandidateResult;

record LocationCandidateResponse(String kind, String name, @JsonInclude(JsonInclude.Include.NON_NULL) String address,
		double lat, double lng) {

	static LocationCandidateResponse from(LocationCandidateResult result) {
		return new LocationCandidateResponse(result.kind(), result.name(), result.address(), result.lat(),
				result.lng());
	}

}
