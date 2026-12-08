package com.pawmap.geocoding.application;

import com.pawmap.geocoding.domain.LocationCandidate;

/**
 * 위치 후보 조회 결과. kind는 CandidateKind 이름이고 address는 없을 수 있다.
 */
public record LocationCandidateResult(String kind, String name, String address, double lat, double lng) {

	public static LocationCandidateResult from(LocationCandidate candidate) {
		return new LocationCandidateResult(candidate.kind().name(), candidate.name(), candidate.address(),
				candidate.coordinates().lat(), candidate.coordinates().lng());
	}
}
