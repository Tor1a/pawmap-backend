package com.pawmap.place.application;

import java.time.Instant;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.review.ReviewTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceModerationServiceIntegrationTest {

	@Autowired
	PlaceModerationService moderationService;

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	TokenIssuer tokenIssuer;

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
	void hideCommittedDuringKakaoLinkUpdateIsNotOverwritten() {
		long place = support.userPlace(support.member("제보자"));

		// 카카오 일괄 연결이 장소를 읽어 고치는 사이에 신고 숨김이 먼저 커밋된다
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			placeRepository.findById(new PlaceId(place)).orElseThrow().markKakaoPlaceNotFound(Instant.now());
			moderationService.hide(place);
		});

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM place WHERE id = ?", String.class, place))
			.isEqualTo("HIDDEN");
		assertThat(jdbcTemplate.queryForObject("SELECT kakao_link_status FROM place WHERE id = ?", String.class, place))
			.isEqualTo("NOT_FOUND");
	}

}
