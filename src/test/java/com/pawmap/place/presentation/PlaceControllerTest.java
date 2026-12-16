package com.pawmap.place.presentation;

import java.util.List;

import com.pawmap.member.presentation.WebMvcSecurityTestConfiguration;
import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.place.application.SearchNearbyPlacesQuery;
import com.pawmap.review.application.ReviewQueryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DB 없이 요청 파라미터 변환만 검증한다. (전체 동작은 PlaceApiIntegrationTest)
 */
@WebMvcTest(PlaceController.class)
// 슬라이스 테스트는 @Configuration을 읽지 않으므로 실제 보안 설정을 가져와 공개 경로임을 함께 확인한다
@Import(WebMvcSecurityTestConfiguration.class)
class PlaceControllerTest {

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	PlaceQueryService placeQueryService;

	@MockitoBean
	ReviewQueryService reviewQueryService;

	@Test
	void radius를_생략하면_기본값_3000을_쓴다() throws Exception {
		given(placeQueryService.searchNearby(any())).willReturn(List.of());

		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9")).andExpect(status().isOk());

		verify(placeQueryService).searchNearby(new SearchNearbyPlacesQuery(37.5, 126.9, 3000, null));
	}

	@ParameterizedTest
	@ValueSource(strings = { "1", "500", "2147483647" })
	void 유효한_radius는_그대로_전달한다(String radius) throws Exception {
		given(placeQueryService.searchNearby(any())).willReturn(List.of());

		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("radius", radius))
			.andExpect(status().isOk());

		verify(placeQueryService)
			.searchNearby(new SearchNearbyPlacesQuery(37.5, 126.9, Integer.parseInt(radius), null));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "0", "-1", "1.5", "abc", "2147483648" })
	void 빈_값이거나_잘못된_radius는_400_ProblemDetail(String radius) throws Exception {
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("radius", radius))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400));

		verifyNoInteractions(placeQueryService);
	}

	@Test
	void 응답에_reviewSummary가_있다() throws Exception {
		given(placeQueryService.getPlace(7)).willReturn(new com.pawmap.place.application.PlaceResult(7, "카페", "CAFE",
				null, 37.5, 126.9, List.of("DOG"), false, List.of(), null, false, "UNKNOWN", "UNKNOWN"));
		given(reviewQueryService.summaries(java.util.Set.of(7L)))
			.willReturn(java.util.Map.of(7L, com.pawmap.review.application.ReviewSummaryResult.empty()));

		mockMvc.perform(get("/api/places/7"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(0))
			.andExpect(jsonPath("$.reviewSummary.pets.DOG").value(0));
	}

	@Test
	void 응답에_크기_요금_값과_값을_정한_근거가_있다() throws Exception {
		var sizeBasis = new com.pawmap.place.application.PetPolicyResult("KCISA", "ALL_AREAS", List.of("DOG"),
				"5kg 이하", null, "없음", java.time.LocalDate.of(2024, 5, 1), true, false);
		var feeBasis = new com.pawmap.place.application.PetPolicyResult("KTO", "PARTIAL", List.of("DOG"), "모두 가능",
				"환경예치금 50,000원", "없음", java.time.LocalDate.of(2023, 5, 1), false, true);
		given(placeQueryService.getPlace(7)).willReturn(new com.pawmap.place.application.PlaceResult(7, "숙소",
				"ACCOMMODATION", null, 33.46, 126.31, List.of("DOG"), false, List.of(sizeBasis, feeBasis), null, false,
				"UP_TO_SMALL", "CHARGED"));
		given(reviewQueryService.summaries(java.util.Set.of(7L)))
			.willReturn(java.util.Map.of(7L, com.pawmap.review.application.ReviewSummaryResult.empty()));

		mockMvc.perform(get("/api/places/7"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.category").value("ACCOMMODATION"))
			.andExpect(jsonPath("$.sizeAllowance").value("UP_TO_SMALL"))
			.andExpect(jsonPath("$.extraFeeStatus").value("CHARGED"))
			.andExpect(jsonPath("$.petPolicies[0].decidesSize").value(true))
			.andExpect(jsonPath("$.petPolicies[0].decidesExtraFee").value(false))
			.andExpect(jsonPath("$.petPolicies[1].decidesSize").value(false))
			.andExpect(jsonPath("$.petPolicies[1].decidesExtraFee").value(true));
	}

}
