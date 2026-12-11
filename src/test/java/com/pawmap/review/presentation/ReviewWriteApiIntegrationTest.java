package com.pawmap.review.presentation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.TokenIssuer;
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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * openapi.yaml 의 POST /api/places/{id}/reviews, PUT·DELETE /api/reviews/{id}, GET /api/members/me/reviews 검증.
 * 동시 요청을 실제 트랜잭션으로 확인해야 하므로 롤백하지 않고 {@link ReviewTestSupport#cleanUp()}으로 정리한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReviewWriteApiIntegrationTest {

	private static final String DOG_REVIEW = """
			{"pets":["DOG"],"sizes":["SMALL"],"visitedArea":"INDOOR","revisit":true,"comment":"  물그릇도   줘요  "}
			""";

	private static final String CAT_REVIEW = """
			{"pets":["CAT"],"sizes":[],"visitedArea":"OUTDOOR_ONLY","revisit":false}
			""";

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
	void 리뷰를_쓰면_201과_정리된_리뷰를_반환한다() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();

		write(member, place, DOG_REVIEW).andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.nickname").value("초코맘"))
			.andExpect(jsonPath("$.pets", contains("DOG")))
			.andExpect(jsonPath("$.sizes", contains("SMALL")))
			.andExpect(jsonPath("$.visitedArea").value("INDOOR"))
			.andExpect(jsonPath("$.revisit").value(true))
			.andExpect(jsonPath("$.comment").value("물그릇도 줘요"))
			.andExpect(jsonPath("$.createdAt").isString())
			.andExpect(jsonPath("$.updatedAt").isString())
			.andExpect(jsonPath("$.placeId").doesNotExist());
	}

	@Test
	void 한줄평이_없으면_comment_키를_생략한다() throws Exception {
		long member = support.member("나비집사");
		long place = support.place();

		write(member, place, CAT_REVIEW).andExpect(status().isCreated())
			.andExpect(jsonPath("$.pets", contains("CAT")))
			.andExpect(jsonPath("$.sizes", empty()))
			.andExpect(jsonPath("$.comment").doesNotExist());
	}

	@Test
	void 인증_없이_쓰면_401() throws Exception {
		long place = support.place();

		mockMvc.perform(post("/api/places/{id}/reviews", place).contentType(MediaType.APPLICATION_JSON)
			.content(DOG_REVIEW))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	@Test
	void 같은_회원이_같은_장소에_두_번_쓰면_409() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		write(member, place, DOG_REVIEW).andExpect(status().isCreated());

		write(member, place, CAT_REVIEW).andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void 강아지인데_크기가_없으면_400() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();

		write(member, place, """
				{"pets":["DOG"],"sizes":[],"visitedArea":"INDOOR","revisit":true}
				""").andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.detail").isString());
	}

	@Test
	void 모르는_enum_값과_빠진_필드는_400() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();

		write(member, place, """
				{"pets":["HAMSTER"],"sizes":[],"visitedArea":"INDOOR","revisit":true}
				""").andExpect(status().isBadRequest());
		write(member, place, """
				{"pets":["CAT"],"sizes":[],"visitedArea":"ROOFTOP","revisit":true}
				""").andExpect(status().isBadRequest());
		write(member, place, """
				{"pets":["CAT"],"sizes":[],"visitedArea":"INDOOR"}
				""").andExpect(status().isBadRequest());
		write(member, place, """
				{"sizes":[],"visitedArea":"INDOOR","revisit":true}
				""").andExpect(status().isBadRequest());
		write(member, place, """
				{"pets":["CAT"],"sizes":[],"visitedArea":"INDOOR","revisit":true,"comment":"%s"}
				""".formatted("가".repeat(201))).andExpect(status().isBadRequest());
	}

	@Test
	void 없는_장소에_쓰면_404() throws Exception {
		long member = support.member("초코맘");

		write(member, Long.MAX_VALUE, DOG_REVIEW).andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		write(member, 0, DOG_REVIEW).andExpect(status().isNotFound());
	}

	@Test
	void 은퇴한_장소에_쓰면_404() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		support.retire(place);

		write(member, place, DOG_REVIEW).andExpect(status().isNotFound());
	}

	@Test
	void 같은_회원이_동시에_두_번_쓰면_하나만_저장되고_나머지는_409() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		String bearer = support.bearer(member);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> futures = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					start.await();
					return mockMvc
						.perform(post("/api/places/{id}/reviews", place).header(HttpHeaders.AUTHORIZATION, bearer)
							.contentType(MediaType.APPLICATION_JSON)
							.content(DOG_REVIEW))
						.andReturn()
						.getResponse()
						.getStatus();
				}));
			}
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> future : futures) {
				statuses.add(future.get(30, TimeUnit.SECONDS));
			}

			assertThat(statuses).containsExactlyInAnyOrder(201, 409);
		}
		finally {
			executor.shutdownNow();
		}
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM review WHERE place_id = ? AND member_id = ?",
				Long.class, place, member))
			.isEqualTo(1L);
	}

	@Test
	void 남의_리뷰를_수정하거나_지우면_403() throws Exception {
		long author = support.member("초코맘");
		long other = support.member("나비집사");
		long place = support.place();
		long review = reviewId(write(author, place, DOG_REVIEW).andReturn());

		edit(other, review, CAT_REVIEW).andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		mockMvc.perform(delete("/api/reviews/{id}", review).header(HttpHeaders.AUTHORIZATION, support.bearer(other)))
			.andExpect(status().isForbidden());
	}

	@Test
	void 없는_리뷰를_수정하거나_지우면_404() throws Exception {
		long member = support.member("초코맘");

		edit(member, Long.MAX_VALUE, CAT_REVIEW).andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/reviews/{id}", Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION,
				support.bearer(member)))
			.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/reviews/{id}", 0).header(HttpHeaders.AUTHORIZATION, support.bearer(member)))
			.andExpect(status().isNotFound());
	}

	@Test
	void 수정하면_200과_바뀐_리뷰를_반환하고_updatedAt이_늘어난다() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		MvcResult written = write(member, place, DOG_REVIEW).andReturn();
		long review = reviewId(written);
		Thread.sleep(5);

		MvcResult edited = edit(member, review, CAT_REVIEW).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(review))
			.andExpect(jsonPath("$.nickname").value("초코맘"))
			.andExpect(jsonPath("$.pets", contains("CAT")))
			.andExpect(jsonPath("$.sizes", empty()))
			.andExpect(jsonPath("$.visitedArea").value("OUTDOOR_ONLY"))
			.andExpect(jsonPath("$.revisit").value(false))
			.andExpect(jsonPath("$.comment").doesNotExist())
			.andReturn();

		Instant createdAt = instant(edited, "$.createdAt");
		Instant updatedAt = instant(edited, "$.updatedAt");
		assertThat(updatedAt).isAfter(createdAt);
		assertThat(createdAt).isEqualTo(instant(written, "$.createdAt"));
		assertThat(jdbcTemplate.queryForObject("SELECT with_cat FROM review WHERE id = ?", Boolean.class, review))
			.isTrue();
	}

	@Test
	void 지운_뒤에는_다시_쓸_수_있다() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		long review = reviewId(write(member, place, DOG_REVIEW).andReturn());

		mockMvc.perform(delete("/api/reviews/{id}", review).header(HttpHeaders.AUTHORIZATION, support.bearer(member)))
			.andExpect(status().isNoContent());

		write(member, place, CAT_REVIEW).andExpect(status().isCreated());
	}

	@Test
	void 은퇴한_장소의_리뷰는_수정_404_삭제_204_내_리뷰_빈_목록() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();
		long review = reviewId(write(member, place, DOG_REVIEW).andReturn());
		support.retire(place);

		edit(member, review, CAT_REVIEW).andExpect(status().isNotFound());
		mine(member, place).andExpect(status().isOk()).andExpect(jsonPath("$.items", empty()));
		mockMvc.perform(delete("/api/reviews/{id}", review).header(HttpHeaders.AUTHORIZATION, support.bearer(member)))
			.andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM review WHERE id = ?", Long.class, review))
			.isZero();
	}

	@Test
	void 내_리뷰는_그_장소의_내_리뷰만_준다() throws Exception {
		long member = support.member("초코맘");
		long other = support.member("나비집사");
		long place = support.place();
		long otherPlace = support.place();
		long review = reviewId(write(member, place, DOG_REVIEW).andReturn());
		write(other, place, CAT_REVIEW).andExpect(status().isCreated());

		mine(member, place).andExpect(status().isOk())
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].id").value(review))
			.andExpect(jsonPath("$.items[0].nickname").value("초코맘"))
			.andExpect(jsonPath("$.items[0].comment").value("물그릇도 줘요"));
		mine(member, otherPlace).andExpect(status().isOk()).andExpect(jsonPath("$.items", empty()));
		mine(member, Long.MAX_VALUE).andExpect(status().isOk()).andExpect(jsonPath("$.items", empty()));
	}

	@Test
	void 내_리뷰는_인증과_placeId가_필요하다() throws Exception {
		long member = support.member("초코맘");
		long place = support.place();

		mockMvc.perform(get("/api/members/me/reviews").param("placeId", String.valueOf(place)))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/members/me/reviews").header(HttpHeaders.AUTHORIZATION, support.bearer(member)))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	private ResultActions write(long member, long place, String body) throws Exception {
		return mockMvc.perform(post("/api/places/{id}/reviews", place)
			.header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions edit(long member, long review, String body) throws Exception {
		return mockMvc.perform(put("/api/reviews/{id}", review).header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions mine(long member, long place) throws Exception {
		return mockMvc.perform(get("/api/members/me/reviews").param("placeId", String.valueOf(place))
			.header(HttpHeaders.AUTHORIZATION, support.bearer(member)));
	}

	private static long reviewId(MvcResult result) throws Exception {
		assertThat(result.getResponse().getStatus()).isEqualTo(201);
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static Instant instant(MvcResult result, String path) throws Exception {
		return Instant.parse(JsonPath.read(result.getResponse().getContentAsString(), path));
	}

	@Test
	void authorCanEditHiddenReviewAndItStaysHidden() throws Exception {
		long place = support.place();
		long author = support.member("작성자");
		long review = reviewId(write(author, place, DOG_REVIEW).andReturn());
		support.hideReview(review);

		edit(author, review, CAT_REVIEW).andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(true));

		assertThat(support.isReviewHidden(review)).isTrue();
	}

}
