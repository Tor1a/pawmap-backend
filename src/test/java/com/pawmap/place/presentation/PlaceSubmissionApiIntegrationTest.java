package com.pawmap.place.presentation;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PlaceRepository;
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
 * openapi.yaml 의 GET /api/place-submissions/nearby, POST /api/place-submissions 검증. 제보 뒤 리뷰는 커밋 이후 이벤트로
 * 만들어지므로 롤백하지 않고 {@link ReviewTestSupport#cleanUp()}으로 정리한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PlaceSubmissionApiIntegrationTest {

	private static final String DOG_REVIEW = """
			{"pets":["DOG"],"sizes":["SMALL"],"visitedArea":"INDOOR","revisit":true,"comment":"좋아요"}""";

	private static final String CAT_REVIEW = """
			{"pets":["CAT"],"sizes":[],"visitedArea":"PARTIAL","revisit":false}""";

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

	/** 다른 테스트 데이터와 겹치지 않도록 테스트마다 다른 곳에서 한다. */
	Location here;

	@BeforeEach
	void setUp() {
		support = new ReviewTestSupport(jdbcTemplate, tokenIssuer, placeRepository, transactionManager);
		ThreadLocalRandom random = ThreadLocalRandom.current();
		here = new Location(34.5 + random.nextDouble(0.5), 127.5 + random.nextDouble(0.5));
	}

	@AfterEach
	void tearDown() {
		support.cleanUp();
	}

	@Test
	void submitCreatesPlaceAndReview() throws Exception {
		long member = support.member("제보자");

		MvcResult result = submit(member, "멍멍카페", "CAFE", here, DOG_REVIEW).andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedToExisting").value(false))
			.andReturn();
		long placeId = placeId(result);

		mockMvc.perform(get("/api/places/{id}", placeId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("멍멍카페"))
			.andExpect(jsonPath("$.category").value("CAFE"))
			.andExpect(jsonPath("$.userSubmitted").value(true))
			.andExpect(jsonPath("$.allowedPets[0]").value("DOG"))
			.andExpect(jsonPath("$.petPolicies[0].source").value("USER"))
			.andExpect(jsonPath("$.petPolicies[0].scope").value("ALL_AREAS"))
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(1));
		mockMvc.perform(get("/api/places/{id}/reviews", placeId))
			.andExpect(jsonPath("$.items[0].nickname").value("제보자"))
			.andExpect(jsonPath("$.items[0].comment").value("좋아요"));
		assertThat(jdbcTemplate.queryForObject("SELECT submitted_by FROM place WHERE id = ?", Long.class, placeId))
			.isEqualTo(member);
	}

	@Test
	void partialAreaBecomesPartialScope() throws Exception {
		long placeId = placeId(submit(support.member("제보자"), "냥냥카페", "CAFE", here, CAT_REVIEW)
			.andExpect(status().isCreated())
			.andReturn());

		mockMvc.perform(get("/api/places/{id}", placeId))
			.andExpect(jsonPath("$.allowedPets[0]").value("CAT"))
			.andExpect(jsonPath("$.petPolicies[0].scope").value("PARTIAL"));
	}

	@Test
	void secondSubmissionSameNameWithin100mLinksAndAddsSecondMembersReview() throws Exception {
		long first = placeId(submit(support.member("첫째"), "멍멍카페", "CAFE", here, DOG_REVIEW).andReturn());

		MvcResult second = submit(support.member("둘째"), "멍멍 카페", "CAFE", north(here, 50), CAT_REVIEW)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedToExisting").value(true))
			.andReturn();

		assertThat(placeId(second)).isEqualTo(first);
		mockMvc.perform(get("/api/places/{id}/reviews", first)).andExpect(jsonPath("$.totalElements").value(2));
	}

	@Test
	void submissionBySameMemberTwiceLinksWithoutSecondReview() throws Exception {
		long member = support.member("제보자");
		long first = placeId(submit(member, "멍멍카페", "CAFE", here, DOG_REVIEW).andReturn());

		MvcResult again = submit(member, "멍멍카페", "CAFE", here, CAT_REVIEW).andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedToExisting").value(true))
			.andReturn();

		assertThat(placeId(again)).isEqualTo(first);
		mockMvc.perform(get("/api/places/{id}/reviews", first))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.items[0].pets[0]").value("DOG"));
	}

	@Test
	void submissionNearActivePublicPlaceLinksWithoutAddingEvidence() throws Exception {
		long publicPlace = support.place("남이섬 카페", here);

		MvcResult result = submit(support.member("제보자"), "남이섬카페", "CAFE", north(here, 30), DOG_REVIEW)
			.andExpect(jsonPath("$.linkedToExisting").value(true))
			.andReturn();

		assertThat(placeId(result)).isEqualTo(publicPlace);
		mockMvc.perform(get("/api/places/{id}", publicPlace))
			.andExpect(jsonPath("$.userSubmitted").value(false))
			.andExpect(jsonPath("$.petPolicies.length()").value(1))
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(1));
	}

	@Test
	void submissionNearRetiredPlaceRevivesItWithSameId() throws Exception {
		long retired = support.place("남이섬 카페", here);
		support.retire(retired);
		long member = support.member("제보자");

		MvcResult result = submit(member, "남이섬 카페", "CAFE", north(here, 20), DOG_REVIEW)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedToExisting").value(true))
			.andReturn();

		assertThat(placeId(result)).isEqualTo(retired);
		// 남은 공공 근거가 나중에 빠져 제보 근거만 남아도 신고할 수 있도록 제보자를 기록한다
		assertThat(jdbcTemplate.queryForObject("SELECT submitted_by FROM place WHERE id = ?", Long.class, retired))
			.isEqualTo(member);
		mockMvc.perform(get("/api/places/{id}", retired))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(1));
	}

	@Test
	void submissionNearHiddenPlaceCreatesNewPlace() throws Exception {
		long hidden = placeId(submit(support.member("첫째"), "멍멍카페", "CAFE", here, DOG_REVIEW).andReturn());
		support.hidePlace(hidden);

		MvcResult result = submit(support.member("둘째"), "멍멍카페", "CAFE", here, DOG_REVIEW)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedToExisting").value(false))
			.andReturn();

		assertThat(placeId(result)).isNotEqualTo(hidden);
	}

	@Test
	void invalidReviewReturns400AndCreatesNoPlace() throws Exception {
		long before = placeCount();

		submit(support.member("제보자"), "멍멍카페", "CAFE", here, """
				{"pets":["DOG"],"sizes":[],"visitedArea":"INDOOR","revisit":true}""").andExpect(status().isBadRequest());

		assertThat(placeCount()).isEqualTo(before);
	}

	@Test
	void unknownCategoryOrBlankNameReturns400() throws Exception {
		long member = support.member("제보자");
		long before = placeCount();

		submit(member, "멍멍카페", "BAKERY", here, DOG_REVIEW).andExpect(status().isBadRequest());
		submit(member, "  ", "CAFE", here, DOG_REVIEW).andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/place-submissions").header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name":"멍멍카페","category":"CAFE","lat":91,"lng":127,"review":%s}""".formatted(DOG_REVIEW)))
			.andExpect(status().isBadRequest());

		assertThat(placeCount()).isEqualTo(before);
	}

	@Test
	void withoutTokenReturns401() throws Exception {
		mockMvc.perform(post("/api/place-submissions").contentType(MediaType.APPLICATION_JSON).content(body("멍멍카페",
				"CAFE", here, DOG_REVIEW)))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/place-submissions/nearby").param("lat", "37.5").param("lng", "127"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void nearbyReturnsActivePlacesWithin100mNearestFirst() throws Exception {
		long member = support.member("제보자");
		long far = support.place("먼 공원", north(here, 80));
		long near = support.place("가까운 카페", north(here, 30));
		support.place("너무 먼 곳", north(here, 150));
		long hidden = support.place("숨긴 곳", north(here, 10));
		support.hidePlace(hidden);

		mockMvc.perform(get("/api/place-submissions/nearby").param("lat", String.valueOf(here.lat()))
			.param("lng", String.valueOf(here.lng()))
			.header(HttpHeaders.AUTHORIZATION, support.bearer(member)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].id").value(near))
			.andExpect(jsonPath("$[0].name").value("가까운 카페"))
			.andExpect(jsonPath("$[0].category").value("CAFE"))
			.andExpect(jsonPath("$[0].distanceMeters").value(30))
			.andExpect(jsonPath("$[1].id").value(far));
	}

	private ResultActions submit(long member, String name, String category, Location location, String review)
			throws Exception {
		return mockMvc.perform(post("/api/place-submissions").header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body(name, category, location, review)));
	}

	private static String body(String name, String category, Location location, String review) {
		return """
				{"name":"%s","category":"%s","lat":%s,"lng":%s,"review":%s}""".formatted(name, category, location.lat(),
				location.lng(), review);
	}

	private long placeId(MvcResult result) throws Exception {
		assertThat(result.getResponse().getStatus()).isEqualTo(201);
		return support.track(((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.placeId")).longValue());
	}

	private long placeCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM place", Long.class);
	}

	/** 북쪽으로 meters 만큼 (위도 1도 ≈ 111,195m). */
	private static Location north(Location from, double meters) {
		return new Location(from.lat() + meters / 111_195.0, from.lng());
	}

	@Test
	void concurrentSameSubmissionsReturnSamePlace() throws Exception {
		for (int round = 0; round < 5; round++) {
			Location location = north(here, round * 1000);
			long first = support.member("첫째");
			long second = support.member("둘째");

			List<MvcResult> results = concurrently(
					List.of(() -> submit(first, "동시카페", "CAFE", location, DOG_REVIEW).andReturn(),
							() -> submit(second, "동시카페", "CAFE", location, CAT_REVIEW).andReturn()));

			long a = placeId(results.get(0));
			long b = placeId(results.get(1));
			assertThat(a).as("round %d", round).isEqualTo(b);
			mockMvc.perform(get("/api/places/{id}/reviews", a)).andExpect(jsonPath("$.totalElements").value(2));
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
