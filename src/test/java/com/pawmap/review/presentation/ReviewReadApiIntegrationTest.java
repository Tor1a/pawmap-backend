package com.pawmap.review.presentation;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * openapi.yaml 의 GET /api/places/{id}/reviews, GET /api/places/{id}/review-summary 검증.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReviewReadApiIntegrationTest {

	private static final String DOG_SMALL_INDOOR_REVISIT = """
			{"pets":["DOG"],"sizes":["SMALL"],"visitedArea":"INDOOR","revisit":true,"comment":"첫째"}
			""";

	private static final String DOG_CAT_LARGE_PARTIAL = """
			{"pets":["DOG","CAT"],"sizes":["LARGE"],"visitedArea":"PARTIAL","revisit":false}
			""";

	private static final String CAT_OUTDOOR_REVISIT = """
			{"pets":["CAT"],"sizes":[],"visitedArea":"OUTDOOR_ONLY","revisit":true}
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
	void 요약은_체크_항목별_개수를_센다() throws Exception {
		long place = placeWithThreeReviews();

		mockMvc.perform(get("/api/places/{id}/review-summary", place))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviewCount").value(3))
			.andExpect(jsonPath("$.pets.DOG").value(2))
			.andExpect(jsonPath("$.pets.CAT").value(2))
			.andExpect(jsonPath("$.sizes.SMALL").value(1))
			.andExpect(jsonPath("$.sizes.MEDIUM").value(0))
			.andExpect(jsonPath("$.sizes.LARGE").value(1))
			.andExpect(jsonPath("$.visitedAreas.INDOOR").value(1))
			.andExpect(jsonPath("$.visitedAreas.OUTDOOR_ONLY").value(1))
			.andExpect(jsonPath("$.visitedAreas.PARTIAL").value(1))
			.andExpect(jsonPath("$.revisitCount").value(2));
	}

	@Test
	void 리뷰가_없는_장소의_요약은_모두_0() throws Exception {
		long place = support.place();

		mockMvc.perform(get("/api/places/{id}/review-summary", place))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviewCount").value(0))
			.andExpect(jsonPath("$.pets.DOG").value(0))
			.andExpect(jsonPath("$.pets.CAT").value(0))
			.andExpect(jsonPath("$.sizes.SMALL").value(0))
			.andExpect(jsonPath("$.sizes.MEDIUM").value(0))
			.andExpect(jsonPath("$.sizes.LARGE").value(0))
			.andExpect(jsonPath("$.visitedAreas.INDOOR").value(0))
			.andExpect(jsonPath("$.visitedAreas.OUTDOOR_ONLY").value(0))
			.andExpect(jsonPath("$.visitedAreas.PARTIAL").value(0))
			.andExpect(jsonPath("$.revisitCount").value(0));
	}

	@Test
	void 목록은_최신순이고_닉네임과_페이지를_따른다() throws Exception {
		long place = placeWithThreeReviews();

		mockMvc.perform(get("/api/places/{id}/reviews", place))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalElements").value(3))
			.andExpect(jsonPath("$.items", hasSize(3)))
			.andExpect(jsonPath("$.items[*].nickname", contains("셋째", "둘째", "첫째")))
			.andExpect(jsonPath("$.items[2].comment").value("첫째"))
			.andExpect(jsonPath("$.items[2].pets", contains("DOG")))
			.andExpect(jsonPath("$.items[1].comment").doesNotExist())
			.andExpect(jsonPath("$.items[0].placeId").doesNotExist());

		mockMvc.perform(get("/api/places/{id}/reviews", place).param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.size").value(2))
			.andExpect(jsonPath("$.totalElements").value(3))
			.andExpect(jsonPath("$.items", hasSize(2)))
			.andExpect(jsonPath("$.items[*].nickname", contains("셋째", "둘째")));

		mockMvc.perform(get("/api/places/{id}/reviews", place).param("size", "2").param("page", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page").value(1))
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].nickname").value("첫째"));
	}

	@Test
	void 잘못된_page와_size는_400() throws Exception {
		long place = support.place();

		mockMvc.perform(get("/api/places/{id}/reviews", place).param("size", "51"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400));
		mockMvc.perform(get("/api/places/{id}/reviews", place).param("size", "0")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/places/{id}/reviews", place).param("page", "-1"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/places/{id}/reviews", place).param("page", "abc"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void 은퇴했거나_없는_장소의_목록과_요약은_404() throws Exception {
		long place = support.place();
		support.retire(place);

		mockMvc.perform(get("/api/places/{id}/reviews", place)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places/{id}/review-summary", place)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places/{id}/reviews", 999_999_999L)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places/{id}/review-summary", 999_999_999L)).andExpect(status().isNotFound());
	}

	private long placeWithThreeReviews() throws Exception {
		long place = support.place();
		write(support.member("첫째"), place, DOG_SMALL_INDOOR_REVISIT).andExpect(status().isCreated());
		write(support.member("둘째"), place, DOG_CAT_LARGE_PARTIAL).andExpect(status().isCreated());
		write(support.member("셋째"), place, CAT_OUTDOOR_REVISIT).andExpect(status().isCreated());
		return place;
	}

	private ResultActions write(long member, long place, String body) throws Exception {
		return mockMvc.perform(post("/api/places/{id}/reviews", place).header(HttpHeaders.AUTHORIZATION, support.bearer(member))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	@Test
	void hiddenReviewExcludedFromListAndSummary() throws Exception {
		long place = support.place();
		long kept = support.member("보임");
		write(kept, place, DOG_SMALL_INDOOR_REVISIT).andExpect(status().isCreated());
		long hiddenAuthor = support.member("숨김");
		long hidden = idOf(write(hiddenAuthor, place, CAT_OUTDOOR_REVISIT).andExpect(status().isCreated()).andReturn());
		support.hideReview(hidden);

		mockMvc.perform(get("/api/places/{id}/reviews", place))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.items[0].nickname").value("보임"))
			.andExpect(jsonPath("$.items[0].hidden").value(false));
		mockMvc.perform(get("/api/places/{id}/review-summary", place))
			.andExpect(jsonPath("$.reviewCount").value(1))
			.andExpect(jsonPath("$.pets.CAT").value(0));
		mockMvc.perform(get("/api/places/{id}", place)).andExpect(jsonPath("$.reviewSummary.reviewCount").value(1));
	}

	@Test
	void hiddenReviewShownInMineWithHiddenTrue() throws Exception {
		long place = support.place();
		long author = support.member("숨김");
		long hidden = idOf(write(author, place, CAT_OUTDOOR_REVISIT).andExpect(status().isCreated()).andReturn());
		support.hideReview(hidden);

		mockMvc.perform(get("/api/members/me/reviews").param("placeId", String.valueOf(place))
			.header(HttpHeaders.AUTHORIZATION, support.bearer(author)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].id").value(hidden))
			.andExpect(jsonPath("$.items[0].hidden").value(true));
	}

	private static long idOf(org.springframework.test.web.servlet.MvcResult result) throws Exception {
		return ((Number) com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id"))
			.longValue();
	}

}
