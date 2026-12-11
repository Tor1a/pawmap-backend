package com.pawmap.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ReviewCommentTest {

	@Test
	void 공백을_정리한다() {
		assertThat(ReviewComment.of("  좋아요   또 갈래요 ").orElseThrow().value()).isEqualTo("좋아요 또 갈래요");
	}

	@Test
	void 공백뿐이거나_null이면_empty() {
		assertThat(ReviewComment.of("   ")).isEmpty();
		assertThat(ReviewComment.of(null)).isEmpty();
	}

	@Test
	void 이백자는_통과() {
		assertThat(ReviewComment.of("가".repeat(200))).isPresent();
	}

	@Test
	void 이백일자는_예외() {
		assertThatThrownBy(() -> ReviewComment.of("가".repeat(201))).isInstanceOf(InvalidReviewException.class);
	}

}
