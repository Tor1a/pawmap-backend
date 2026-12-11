package com.pawmap.place.application;

import java.util.Set;

/**
 * 제보와 함께 보낸 리뷰 (원시값). 장소 근거에는 pets·visitedArea 만 쓰고, 나머지는 {@link PlaceSubmitted} 로 리뷰 쪽에 넘긴다.
 * 값의 규칙은 리뷰 쪽이 검증한다.
 * @param pets {@code DOG}, {@code CAT}
 * @param sizes {@code SMALL}, {@code MEDIUM}, {@code LARGE}
 * @param visitedArea {@code INDOOR}, {@code OUTDOOR_ONLY}, {@code PARTIAL}
 * @param comment 없으면 null
 */
public record SubmittedReview(Set<String> pets, Set<String> sizes, String visitedArea, boolean revisit,
		String comment) {
}
