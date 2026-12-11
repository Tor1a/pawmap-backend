package com.pawmap.geocoding.presentation;

import java.util.List;

import com.pawmap.geocoding.application.LocationCandidateResult;
import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearchUnavailableException;
import com.pawmap.geocoding.application.SearchLocationsService;
import com.pawmap.member.presentation.WebMvcSecurityTestConfiguration;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LocationController.class)
// 슬라이스 테스트는 @Configuration을 읽지 않으므로 실제 보안 설정을 가져와 공개 경로임을 함께 확인한다
@Import(WebMvcSecurityTestConfiguration.class)
class LocationControllerTest {

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	SearchLocationsService searchLocationsService;

	@Test
	void 후보를_명세_형식으로_반환한다() throws Exception {
		given(searchLocationsService.search("명동")).willReturn(List.of(
				new LocationCandidateResult("REGION", "서울 중구 명동", null, 37.56, 126.98),
				new LocationCandidateResult("PLACE", "명동성당", "서울 중구 명동길 74", 37.563, 126.987)));

		mockMvc.perform(get("/api/locations/search").param("q", "명동"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].kind").value("REGION"))
			.andExpect(jsonPath("$[0].name").value("서울 중구 명동"))
			.andExpect(jsonPath("$[0].address").doesNotExist())
			.andExpect(jsonPath("$[0].lat").isNumber())
			.andExpect(jsonPath("$[0].lng").isNumber())
			.andExpect(jsonPath("$[1].kind").value("PLACE"))
			.andExpect(jsonPath("$[1].address").value("서울 중구 명동길 74"));
	}

	@Test
	void 결과가_없으면_빈_배열() throws Exception {
		given(searchLocationsService.search("없는곳")).willReturn(List.of());

		mockMvc.perform(get("/api/locations/search").param("q", "없는곳"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void q가_없으면_400() throws Exception {
		mockMvc.perform(get("/api/locations/search"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400));

		verifyNoInteractions(searchLocationsService);
	}

	@Test
	void 서비스가_잘못된_검색어로_거부하면_400_ProblemDetail() throws Exception {
		given(searchLocationsService.search("")).willThrow(new IllegalArgumentException("검색어는 비어 있을 수 없습니다"));

		mockMvc.perform(get("/api/locations/search").param("q", ""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.detail").value("검색어는 비어 있을 수 없습니다"));
	}

	@Test
	void 검색이_모두_실패하면_502_ProblemDetail() throws Exception {
		given(searchLocationsService.search("명동")).willThrow(new LocationSearchFailedException("secret-key 응답"));

		mockMvc.perform(get("/api/locations/search").param("q", "명동"))
			.andExpect(status().isBadGateway())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(502))
			.andExpect(jsonPath("$.detail").value("지명 검색 서비스에 연결하지 못했습니다"));
	}

	@Test
	void 키가_없으면_503_ProblemDetail() throws Exception {
		given(searchLocationsService.search("명동")).willThrow(new LocationSearchUnavailableException("내부 메시지"));

		mockMvc.perform(get("/api/locations/search").param("q", "명동"))
			.andExpect(status().isServiceUnavailable())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(503))
			.andExpect(jsonPath("$.detail").value("지명 검색이 설정되지 않았습니다"));
	}
}
