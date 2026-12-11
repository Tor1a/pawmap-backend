package com.pawmap.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ReviewTest {

	private static final Instant T0 = Instant.parse("2026-12-11T00:00:00Z");

	private static ReviewChecks checks(VisitedArea area) {
		return new ReviewChecks(Set.of(PetType.DOG), Set.of(PetSize.SMALL), area, true);
	}

	private static Review review() {
		return Review.write(new PlaceId(1), new MemberId(2), checks(VisitedArea.INDOOR), null, T0);
	}

	@Test
	void 작성하면_생성_수정_시각이_같다() {
		Review review = review();
		assertThat(review.createdAt()).isEqualTo(T0);
		assertThat(review.updatedAt()).isEqualTo(T0);
		assertThat(review.id()).isEmpty();
		assertThat(review.comment()).isEmpty();
	}

	@Test
	void 수정하면_수정_시각만_바뀐다() {
		Review review = review();
		Instant t1 = T0.plusSeconds(60);
		ReviewComment comment = ReviewComment.of("좋아요").orElseThrow();
		review.edit(checks(VisitedArea.PARTIAL), comment, t1);
		assertThat(review.createdAt()).isEqualTo(T0);
		assertThat(review.updatedAt()).isEqualTo(t1);
		assertThat(review.checks().visitedArea()).isEqualTo(VisitedArea.PARTIAL);
		assertThat(review.comment()).contains(comment);
	}

	@Test
	void 작성자_여부() {
		Review review = review();
		assertThat(review.isWrittenBy(new MemberId(2))).isTrue();
		assertThat(review.isWrittenBy(new MemberId(3))).isFalse();
	}

	@Test
	void ID는_양수여야_한다() {
		assertThatThrownBy(() -> new ReviewId(0)).isInstanceOf(InvalidReviewException.class);
		assertThatThrownBy(() -> new PlaceId(0)).isInstanceOf(InvalidReviewException.class);
		assertThatThrownBy(() -> new MemberId(0)).isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void hideIsIdempotent() {
		Review review = review();

		review.hide();
		review.hide();

		assertThat(review.isHidden()).isTrue();
	}

}
