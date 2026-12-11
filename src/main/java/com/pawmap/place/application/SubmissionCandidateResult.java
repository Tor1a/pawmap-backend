package com.pawmap.place.application;

/**
 * 제보하려는 위치 근처의 보이는 장소. 제보 전에 이미 있는 장소인지 보여주는 데 쓴다.
 * @param distanceMeters 제보 위치에서의 거리 (반올림한 미터)
 */
public record SubmissionCandidateResult(long id, String name, String category, double lat, double lng,
		long distanceMeters) {
}
