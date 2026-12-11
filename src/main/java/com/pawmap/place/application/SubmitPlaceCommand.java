package com.pawmap.place.application;

/**
 * 장소 제보 입력.
 * @param category {@code PlaceCategory} 이름 (모르는 값이면 400)
 */
public record SubmitPlaceCommand(String name, String category, double lat, double lng, SubmittedReview review) {
}
