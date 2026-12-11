package com.pawmap.review.application;

import java.time.Instant;
import java.util.List;

import com.pawmap.review.domain.Review;
import com.pawmap.review.domain.ReviewComment;

/**
 * 리뷰 한 건. pets·sizes 는 enum 선언 순서(DOG, CAT / SMALL, MEDIUM, LARGE).
 *
 * @param comment 한줄평, 없으면 null
 * @param hidden 신고가 쌓여 숨겼는지 (장소 리뷰 목록에는 숨긴 리뷰가 없으므로 항상 false)
 */
public record ReviewResult(long id, long placeId, String nickname, List<String> pets, List<String> sizes,
		String visitedArea, boolean revisit, String comment, Instant createdAt, Instant updatedAt, boolean hidden) {

	static ReviewResult of(Review review, String nickname) {
		var checks = review.checks();
		return new ReviewResult(review.id().orElseThrow().value(), review.placeId().value(), nickname,
				checks.pets().stream().sorted().map(Enum::name).toList(),
				checks.sizes().stream().sorted().map(Enum::name).toList(), checks.visitedArea().name(),
				checks.revisit(), review.comment().map(ReviewComment::value).orElse(null), review.createdAt(),
				review.updatedAt(), review.isHidden());
	}

}
