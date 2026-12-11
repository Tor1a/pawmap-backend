package com.pawmap.place.application;

/**
 * 장소 제보가 커밋되었다. 리뷰 컨텍스트가 받아 제보자의 리뷰를 만든다.
 * @param placeId 새로 만들었거나 연결된 장소
 */
public record PlaceSubmitted(long placeId, long memberId, SubmittedReview review) {
}
