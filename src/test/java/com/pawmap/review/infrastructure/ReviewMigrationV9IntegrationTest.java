package com.pawmap.review.infrastructure;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.review.ReviewTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V9 의 review 테이블 제약 검증. 실제로 커밋한 뒤 {@link ReviewTestSupport#cleanUp()}으로 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReviewMigrationV9IntegrationTest {

	private static final String INSERT = """
			INSERT INTO review (place_id, member_id, with_dog, with_cat, size_small, size_medium, size_large,
			                    visited_area, revisit, comment, created_at, updated_at)
			VALUES (?, ?, ?, ?, ?, false, false, 'INDOOR', true, null, now(), now())
			""";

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
	void 같은_장소_같은_회원의_두_번째_행은_거부한다() {
		long member = support.member("V9 테스트");
		long place = support.place();
		jdbcTemplate.update(INSERT, place, member, true, false, true);

		assertThatThrownBy(() -> jdbcTemplate.update(INSERT, place, member, false, true, false))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_review_place_member");
	}

	@Test
	void 반려동물이_하나도_없으면_거부한다() {
		long member = support.member("V9 테스트");
		long place = support.place();

		assertThatThrownBy(() -> jdbcTemplate.update(INSERT, place, member, false, false, false))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_review_pet_required");
	}

}
