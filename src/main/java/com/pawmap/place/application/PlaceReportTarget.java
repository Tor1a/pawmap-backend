package com.pawmap.place.application;

/**
 * 신고할 수 있는 장소와 제보자 (자기 제보 신고를 거부하는 데 쓴다).
 */
public record PlaceReportTarget(long placeId, long submitterId) {
}
