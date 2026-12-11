package com.pawmap.review.application;

import java.time.Instant;
import java.util.List;

/**
 * 조회용 리뷰 한 줄. {@link ReviewResult} 에서 닉네임 대신 작성 회원 ID 를 가진다 (닉네임은 member 컨텍스트에서 가져온다).
 */
public record ReviewRow(long id, long placeId, long memberId, List<String> pets, List<String> sizes,
		String visitedArea, boolean revisit, String comment, Instant createdAt, Instant updatedAt) {
}
