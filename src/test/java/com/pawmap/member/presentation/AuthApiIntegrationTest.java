package com.pawmap.member.presentation;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.application.AccessTokenDenylist;
import com.pawmap.member.application.AuthUnavailableException;
import com.pawmap.member.application.SocialProfile;
import com.pawmap.member.application.MemberSuspensionService;
import com.pawmap.member.domain.SocialProvider;
import com.pawmap.member.infrastructure.KakaoOAuthClient;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * openapi.yaml 의 /api/auth/*, /api/members/me 동작 검증. 소셜 제공자는 가짜(mock)로 바꾼다.
 */
@SpringBootTest(properties = { "pawmap.auth.allowed-redirect-uris=" + AuthApiIntegrationTest.REDIRECT,
		"pawmap.auth.cookie-secure=true" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthApiIntegrationTest {

	static final String REDIRECT = "http://localhost:5173/auth/callback";

	static final String COOKIE = "pawmap_refresh";

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	KakaoOAuthClient kakao;

	@Autowired
	MemberSuspensionService memberSuspensionService;

	@BeforeEach
	void fakeKakao() {
		given(kakao.provider()).willReturn(SocialProvider.KAKAO);
		given(kakao.isAvailable()).willReturn(true);
		given(kakao.fetchProfile(anyString(), anyString(), any())).willAnswer(invocation -> new SocialProfile(
				SocialProvider.KAKAO, "kakao-" + invocation.getArgument(0, String.class), "초코맘"));
	}

	@Test
	void loginSetsRefreshCookie() throws Exception {
		MvcResult result = login("KaKaO")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isString())
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.member.id").isNumber())
			.andExpect(jsonPath("$.member.nickname").value("초코맘"))
			.andExpect(jsonPath("$.member.role").value("USER"))
			.andExpect(jsonPath("$.refreshToken").doesNotExist())
			.andReturn();

		String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(setCookie).startsWith(COOKIE + "=")
			.contains("HttpOnly", "Path=/api/auth", "SameSite=Lax", "Max-Age=1209600", "Secure");
		assertThat(result.getResponse().getCookie(COOKIE).getValue()).isNotBlank();
	}

	@Test
	void meRequiresToken() throws Exception {
		mockMvc.perform(get("/api/members/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(401));
		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
			.andExpect(status().isUnauthorized());

		MvcResult login = login("kakao").andReturn();
		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(memberId(login)))
			.andExpect(jsonPath("$.nickname").value("초코맘"))
			.andExpect(jsonPath("$.role").value("USER"));
	}

	@Test
	void refreshRotatesCookie() throws Exception {
		Cookie original = login("kakao").andReturn().getResponse().getCookie(COOKIE);

		MvcResult refreshed = mockMvc.perform(post("/api/auth/refresh").cookie(original))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isString())
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.member.nickname").value("초코맘"))
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=1209600")))
			.andReturn();
		Cookie rotated = refreshed.getResponse().getCookie(COOKIE);
		assertThat(rotated.getValue()).isNotBlank().isNotEqualTo(original.getValue());

		mockMvc.perform(post("/api/auth/refresh").cookie(original))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
		mockMvc.perform(post("/api/auth/refresh"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
	}

	@Test
	void logoutDeniesAccessToken() throws Exception {
		MvcResult login = login("kakao").andReturn();
		Cookie cookie = login.getResponse().getCookie(COOKIE);
		String bearer = bearer(login);

		mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer).cookie(cookie))
			.andExpect(status().isNoContent())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
		// 이미 무효인 토큰·토큰 없음도 204
		mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer).cookie(cookie))
			.andExpect(status().isNoContent());
		mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer garbage"))
			.andExpect(status().isNoContent());
		mockMvc.perform(post("/api/auth/logout")).andExpect(status().isNoContent());
	}

	@Test
	void suspensionDeniesOldAccessTokenAndRefreshCookie() throws Exception {
		MvcResult login = login("kakao", "suspend-me").andExpect(status().isOk()).andReturn();
		Cookie cookie = login.getResponse().getCookie(COOKIE);

		memberSuspensionService.suspend(memberId(login));

		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		mockMvc.perform(post("/api/auth/refresh").cookie(cookie))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
		login("kakao", "suspend-me").andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	@Test
	void refreshReuseDeniesEarlierAccessTokens() throws Exception {
		MvcResult login = login("kakao").andReturn();
		Cookie r1 = login.getResponse().getCookie(COOKIE);
		MvcResult refreshed = mockMvc.perform(post("/api/auth/refresh").cookie(r1))
			.andExpect(status().isOk())
			.andReturn();

		// 이미 쓴 r1이 다시 오면 탈취로 본다
		mockMvc.perform(post("/api/auth/refresh").cookie(r1)).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(refreshed)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void logoutRacingRefreshDeniesTheRacingAccessToken() throws Exception {
		Cookie r1 = login("kakao").andReturn().getResponse().getCookie(COOKIE);
		MvcResult refreshed = mockMvc.perform(post("/api/auth/refresh").cookie(r1))
			.andExpect(status().isOk())
			.andReturn();
		Cookie r2 = refreshed.getResponse().getCookie(COOKIE);

		// 갱신과 겹친 로그아웃: 탭 하나는 옛 쿠키(r1)로 로그아웃
		mockMvc.perform(post("/api/auth/logout").cookie(r1)).andExpect(status().isNoContent());

		mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(refreshed)))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/auth/refresh").cookie(r2)).andExpect(status().isUnauthorized());
	}

	@Test
	void unknownProvider400() throws Exception {
		login("google").andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	@Test
	void invalidRedirectUri400() throws Exception {
		mockMvc
			.perform(post("/api/auth/kakao/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"c\",\"redirectUri\":\"http://evil.example/cb\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400));
		mockMvc
			.perform(post("/api/auth/kakao/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"redirectUri\":\"" + REDIRECT + "\"}"))
			.andExpect(status().isBadRequest());
	}

	@Nested
	class WhenRedisIsDown {

		@MockitoBean
		AccessTokenDenylist denylist;

		@BeforeEach
		void redisDown() {
			given(denylist.isDenied(anyString()))
				.willThrow(new AuthUnavailableException("down", new RuntimeException()));
			// 로그인(세대 읽기)은 되도록 currentGeneration은 기본값 0을 돌려준다. 검증은 isDenied에서 실패한다
		}

		@Test
		void redisDownDeniesProtectedButKeepsPublic() throws Exception {
			MvcResult login = login("kakao").andExpect(status().isOk()).andReturn();

			mockMvc.perform(get("/api/members/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
				.andExpect(status().isUnauthorized());
			mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "127"))
				.andExpect(status().isOk());
			// 공개 조회는 토큰을 보내도 무시하고 동작한다
			mockMvc
				.perform(get("/api/places").param("lat", "37.5")
					.param("lng", "127")
					.header(HttpHeaders.AUTHORIZATION, bearer(login)))
				.andExpect(status().isOk());
		}

	}

	private ResultActions login(String provider) throws Exception {
		return login(provider, UUID.randomUUID().toString());
	}

	/** 가짜 카카오는 code로 제공자 사용자 ID를 만들므로 같은 code면 같은 회원이다. */
	private ResultActions login(String provider, String code) throws Exception {
		return mockMvc.perform(post("/api/auth/" + provider + "/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"" + code + "\",\"redirectUri\":\"" + REDIRECT + "\"}"));
	}

	private static String bearer(MvcResult login) throws Exception {
		return "Bearer " + JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
	}

	private static long memberId(MvcResult login) throws Exception {
		return ((Number) JsonPath.read(login.getResponse().getContentAsString(), "$.member.id")).longValue();
	}

}
