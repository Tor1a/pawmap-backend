package com.pawmap.report.presentation;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.report.domain.ReportHidingPolicy;
import com.pawmap.review.ReviewTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * openapi.yaml 의 POST /api/reports 와 자동 숨김 검증. 숨김은 커밋 뒤 이벤트로 일어나므로 롤백하지 않고
 * {@link ReviewTestSupport#cleanUp()}으로 정리한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReportApiIntegrationTest {

	private static final String DOG_REVIEW = """
			{"pets":["DOG"],"sizes":["SMALL"],"visitedArea":"INDOOR","revisit":true}""";

	/** 자동 숨김 기준(서로 다른 회원 수). 2026-12-14 대표 결정으로 10명. */
	private static final int THRESHOLD = ReportHidingPolicy.THRESHOLD;

	@Autowired
	MockMvc mockMvc;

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
	void thresholdDistinctReportersHidePlace() throws Exception {
		long place = support.userPlace(support.member("제보자"));

		report(support.member("신고1"), "PLACE", place, "PETS_NOT_ALLOWED", "고양이 안 됨").andExpect(status().isCreated());
		for (int i = 2; i < THRESHOLD; i++) {
			report(support.member("신고" + i), "PLACE", place, "NOT_EXIST", null).andExpect(status().isCreated());
		}
		mockMvc.perform(get("/api/places/{id}", place)).andExpect(status().isOk());

		report(support.member("신고" + THRESHOLD), "PLACE", place, "OTHER", null).andExpect(status().isCreated());

		mockMvc.perform(get("/api/places/{id}", place)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(jsonPath("$[?(@.id == " + place + ")]").isEmpty());
	}

	@Test
	void thresholdReportersHideReview() throws Exception {
		long place = support.place();
		long author = support.member("작성자");
		long review = writeReview(author, place);

		for (int i = 1; i < THRESHOLD; i++) {
			report(support.member("신고" + i), "REVIEW", review, "ABUSIVE", null).andExpect(status().isCreated());
		}
		mockMvc.perform(get("/api/places/{id}/reviews", place)).andExpect(jsonPath("$.totalElements").value(1));
		mockMvc.perform(get("/api/places/{id}/review-summary", place)).andExpect(jsonPath("$.reviewCount").value(1));

		report(support.member("신고" + THRESHOLD), "REVIEW", review, "ABUSIVE", null).andExpect(status().isCreated());

		mockMvc.perform(get("/api/places/{id}/reviews", place)).andExpect(jsonPath("$.totalElements").value(0));
		mockMvc.perform(get("/api/places/{id}/review-summary", place)).andExpect(jsonPath("$.reviewCount").value(0));
		mockMvc.perform(get("/api/members/me/reviews").param("placeId", String.valueOf(place))
			.header(HttpHeaders.AUTHORIZATION, support.bearer(author)))
			.andExpect(jsonPath("$.items[0].hidden").value(true));
	}

	@Test
	void reportOnHiddenTarget404() throws Exception {
		long place = support.userPlace(support.member("제보자"));
		for (int i = 1; i <= THRESHOLD; i++) {
			report(support.member("신고" + i), "PLACE", place, "NOT_EXIST", null).andExpect(status().isCreated());
		}

		report(support.member("신고" + (THRESHOLD + 1)), "PLACE", place, "NOT_EXIST", null)
			.andExpect(status().isNotFound());
	}

	@Test
	void duplicateReport409() throws Exception {
		long place = support.userPlace(support.member("제보자"));
		long reporter = support.member("신고자");

		report(reporter, "PLACE", place, "NOT_EXIST", null).andExpect(status().isCreated());
		report(reporter, "PLACE", place, "DUPLICATE", null).andExpect(status().isConflict());
	}

	@Test
	void selfReport403() throws Exception {
		long submitter = support.member("제보자");
		long place = support.userPlace(submitter);
		long review = writeReview(submitter, place);

		report(submitter, "PLACE", place, "NOT_EXIST", null).andExpect(status().isForbidden());
		report(submitter, "REVIEW", review, "ABUSIVE", null).andExpect(status().isForbidden());
	}

	@Test
	void publicMissingOrRetiredPlaceReport404() throws Exception {
		long reporter = support.member("신고자");
		long publicPlace = support.place();
		long retired = support.place();
		support.retire(retired);

		report(reporter, "PLACE", publicPlace, "NOT_EXIST", null).andExpect(status().isNotFound());
		report(reporter, "PLACE", retired, "NOT_EXIST", null).andExpect(status().isNotFound());
		report(reporter, "PLACE", 999_999_999L, "NOT_EXIST", null).andExpect(status().isNotFound());
		report(reporter, "REVIEW", 999_999_999L, "ABUSIVE", null).andExpect(status().isNotFound());
	}

	@Test
	void invalidInput400() throws Exception {
		long place = support.userPlace(support.member("제보자"));
		long reporter = support.member("신고자");

		report(reporter, "PLACE", place, "ABUSIVE", null).andExpect(status().isBadRequest());
		report(reporter, "MEMBER", place, "OTHER", null).andExpect(status().isBadRequest());
		report(reporter, "PLACE", place, "WHATEVER", null).andExpect(status().isBadRequest());
		report(reporter, "PLACE", place, "OTHER", "가".repeat(201)).andExpect(status().isBadRequest());
		report(reporter, "PLACE", 0, "OTHER", null).andExpect(status().isBadRequest());
	}

	@Test
	void withoutToken401() throws Exception {
		mockMvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
			.content("{\"targetType\":\"PLACE\",\"targetId\":1,\"reason\":\"OTHER\"}"))
			.andExpect(status().isUnauthorized());
	}

	private ResultActions report(long member, String targetType, long targetId, String reason, String memo)
			throws Exception {
		String memoJson = memo == null ? "" : ",\"memo\":\"" + memo + "\"";
		return mockMvc.perform(post("/api/reports").header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"targetType\":\"%s\",\"targetId\":%d,\"reason\":\"%s\"%s}".formatted(targetType, targetId, reason,
					memoJson)));
	}

	private long writeReview(long member, long place) throws Exception {
		String body = mockMvc
			.perform(post("/api/places/{id}/reviews", place).header(HttpHeaders.AUTHORIZATION, support.bearer(member))
				.contentType(MediaType.APPLICATION_JSON)
				.content(DOG_REVIEW))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	@Test
	void lastTwoConcurrentReportsStillHidePlace() throws Exception {
		for (int round = 0; round < 5; round++) {
			long place = support.userPlace(support.member("제보자"));
			for (int i = 1; i <= THRESHOLD - 2; i++) {
				report(support.member("신고" + i), "PLACE", place, "NOT_EXIST", null).andExpect(status().isCreated());
			}
			long nextToLast = support.member("신고" + (THRESHOLD - 1));
			long last = support.member("신고" + THRESHOLD);

			List<MvcResult> results = concurrently(
					List.of(() -> report(nextToLast, "PLACE", place, "NOT_EXIST", null).andReturn(),
							() -> report(last, "PLACE", place, "NOT_EXIST", null).andReturn()));

			assertThat(results).allSatisfy(r -> assertThat(r.getResponse().getStatus()).isEqualTo(201));
			assertThat(jdbcTemplate.queryForObject("SELECT status FROM place WHERE id = ?", String.class, place))
				.as("round %d", round)
				.isEqualTo("HIDDEN");
		}
	}

	/** 모든 요청을 동시에 시작해 결과를 모은다. */
	private List<MvcResult> concurrently(List<java.util.concurrent.Callable<MvcResult>> requests) throws Exception {
		java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(requests.size());
		java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
		java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(requests.size());
		try {
			List<java.util.concurrent.Future<MvcResult>> futures = new java.util.ArrayList<>();
			for (java.util.concurrent.Callable<MvcResult> request : requests) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					start.await();
					return request.call();
				}));
			}
			assertThat(ready.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
			start.countDown();
			List<MvcResult> results = new java.util.ArrayList<>();
			for (java.util.concurrent.Future<MvcResult> future : futures) {
				results.add(future.get(30, java.util.concurrent.TimeUnit.SECONDS));
			}
			return results;
		}
		finally {
			executor.shutdownNow();
		}
	}

}
