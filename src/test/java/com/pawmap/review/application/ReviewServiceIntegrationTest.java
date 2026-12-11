package com.pawmap.review.application;

import java.util.Set;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.review.ReviewTestSupport;
import com.pawmap.review.domain.InvalidReviewException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.pawmap.review.domain.ReviewId;
import com.pawmap.review.domain.ReviewRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 제보·신고가 쓰는 리뷰 application 메서드 검증.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReviewServiceIntegrationTest {

	private static final ReviewCommand DOG = new ReviewCommand(Set.of("DOG"), Set.of("SMALL"), "INDOOR", true, "좋아요");

	private static final ReviewCommand CAT = new ReviewCommand(Set.of("CAT"), Set.of(), "PARTIAL", false, null);

	@Autowired
	ReviewService reviewService;

	@Autowired
	ReviewQueryService reviewQueryService;

	@Autowired
	ReviewRepository reviewRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TokenIssuer tokenIssuer;

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	PlatformTransactionManager transactionManager;

	ReviewTestSupport support;

	@BeforeEach
	void setUp() {
		support = new ReviewTestSupport(jdbcTemplate, tokenIssuer, placeRepository, transactionManager);
	}

	@AfterEach
	void tearDown() {
		support.cleanUp();
	}

	@Test
	void validateRejectsDogWithoutSize() {
		assertThatThrownBy(
				() -> reviewService.validate(new ReviewCommand(Set.of("DOG"), Set.of(), "INDOOR", true, null)))
			.isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void validateAcceptsValidCommand() {
		reviewService.validate(DOG);
	}

	@Test
	void writeForSubmissionWritesReview() {
		long place = support.place();
		long member = support.member("제보자");

		reviewService.writeForSubmission(member, place, DOG);

		assertThat(reviewService.mine(member, place)).singleElement()
			.satisfies(r -> assertThat(r.comment()).isEqualTo("좋아요"));
	}

	@Test
	void writeForSubmissionSkipsWhenReviewExists() {
		long place = support.place();
		long member = support.member("제보자");
		reviewService.write(member, place, DOG);

		reviewService.writeForSubmission(member, place, CAT);

		assertThat(reviewService.mine(member, place)).singleElement()
			.satisfies(r -> assertThat(r.pets()).containsExactly("DOG"));
	}

	@Test
	void hideHidesReviewAndIgnoresMissing() {
		long place = support.place();
		long member = support.member("작성자");
		long review = reviewService.write(member, place, DOG).id();

		reviewService.hide(review);
		reviewService.hide(review);
		reviewService.hide(999_999_999L);

		assertThat(support.isReviewHidden(review)).isTrue();
	}

	@Test
	void reportTargetOnlyForVisibleReviewOnVisiblePlace() {
		long place = support.place();
		long member = support.member("작성자");
		long review = reviewService.write(member, place, DOG).id();

		assertThat(reviewQueryService.reportTarget(review)).hasValue(new ReviewReportTarget(review, member));
		assertThat(reviewQueryService.reportTarget(999_999_999L)).isEmpty();
		assertThat(reviewQueryService.reportTarget(0)).isEmpty();

		reviewService.hide(review);
		assertThat(reviewQueryService.reportTarget(review)).isEmpty();
	}

	@Test
	void reportTargetEmptyWhenPlaceRetired() {
		long place = support.place();
		long member = support.member("작성자");
		long review = reviewService.write(member, place, DOG).id();
		support.retire(place);

		assertThat(reviewQueryService.reportTarget(review)).isEmpty();
	}

	@Test
	void hideCommittedDuringEditIsNotOverwritten() {
		long place = support.place();
		long member = support.member("작성자");
		long review = reviewService.write(member, place, DOG).id();

		// 작성자가 리뷰를 읽어 고치는 사이에 신고 숨김이 먼저 커밋된다
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			reviewService.edit(member, review, CAT);
			reviewService.hide(review);
		});

		assertThat(support.isReviewHidden(review)).isTrue();
		assertThat(reviewService.mine(member, place)).singleElement()
			.satisfies(r -> assertThat(r.pets()).containsExactly("CAT"));
	}

	@Test
	void editCommittedDuringHideIsNotOverwritten() {
		long place = support.place();
		long member = support.member("작성자");
		long review = reviewService.write(member, place, DOG).id();

		// 숨김이 리뷰를 읽은 사이에 작성자의 수정이 먼저 커밋된다
		TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
		requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			reviewRepository.findById(new ReviewId(review)).orElseThrow().hide();
			requiresNew.executeWithoutResult(inner -> reviewService.edit(member, review, CAT));
		});

		assertThat(support.isReviewHidden(review)).isTrue();
		assertThat(reviewService.mine(member, place)).singleElement()
			.satisfies(r -> assertThat(r.pets()).containsExactly("CAT"));
	}

}
