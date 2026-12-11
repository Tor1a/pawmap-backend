package com.pawmap.place.presentation;

import com.pawmap.place.application.SubmissionCandidateResult;

/**
 * openapi.yaml 의 SubmissionCandidate.
 */
record SubmissionCandidateResponse(long id, String name, String category, double lat, double lng,
		long distanceMeters) {

	static SubmissionCandidateResponse from(SubmissionCandidateResult result) {
		return new SubmissionCandidateResponse(result.id(), result.name(), result.category(), result.lat(),
				result.lng(), result.distanceMeters());
	}

}
