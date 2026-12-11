package com.pawmap.place.application;

/**
 * @param linkedToExisting 같은 장소가 이미 있어(은퇴한 장소를 되살린 경우 포함) 새로 만들지 않았는지
 */
public record PlaceSubmissionResult(long placeId, boolean linkedToExisting) {
}
