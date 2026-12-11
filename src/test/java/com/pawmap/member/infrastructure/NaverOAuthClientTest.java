package com.pawmap.member.infrastructure;

import com.pawmap.member.application.SocialLoginFailedException;
import com.pawmap.member.application.SocialLoginUnavailableException;
import com.pawmap.member.application.SocialProfile;
import com.pawmap.member.domain.SocialProvider;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NaverOAuthClientTest {

	private static final String AUTH = "https://nid.test";

	private static final String API = "https://openapi.test";

	private static final String SECRET = "naver-client-secret-xyz";

	private static final String CODE = "auth-code-123";

	private final RestClient.Builder builder = RestClient.builder();

	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	private final NaverOAuthClient client = new NaverOAuthClient(builder,
			new AuthProperties.Provider("naver-id", SECRET, AUTH, API));

	@Test
	void exchangesCodeAndReadsProfile() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andExpect(method(HttpMethod.POST))
			.andExpect(content().formDataContains(java.util.Map.of("grant_type", "authorization_code", "client_id",
					"naver-id", "client_secret", SECRET, "code", CODE, "state", "st-1")))
			.andRespond(withSuccess("{\"access_token\":\"tok-1\",\"token_type\":\"bearer\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(API + "/v1/nid/me")).andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer tok-1"))
			.andRespond(withSuccess(
					"{\"resultcode\":\"00\",\"message\":\"success\",\"response\":{\"id\":\"abc123\",\"nickname\":\"초코맘\"}}",
					MediaType.APPLICATION_JSON));

		assertThat(client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isEqualTo(new SocialProfile(SocialProvider.NAVER, "abc123", "초코맘"));
		server.verify();
	}

	@Test
	void tokenErrorBodyIsFailure() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andRespond(withSuccess(
				"{\"error\":\"invalid_request\",\"error_description\":\"no valid data in session\"}",
				MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginFailedException.class)
			.hasMessageNotContaining(CODE)
			.hasMessageNotContaining(SECRET)
			.hasNoCause();
	}

	@Test
	void nonOkResultCodeIsFailure() {
		server.expect(requestTo(AUTH + "/oauth2.0/token"))
			.andRespond(withSuccess("{\"access_token\":\"tok-1\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(API + "/v1/nid/me")).andRespond(
				withSuccess("{\"resultcode\":\"024\",\"message\":\"Authentication failed\"}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginFailedException.class);
	}

	@Test
	void malformedSuccessBodiesAreUnavailable() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginUnavailableException.class);

		server.reset();
		server.expect(requestTo(AUTH + "/oauth2.0/token"))
			.andRespond(withSuccess("{\"access_token\":\"tok-1\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(API + "/v1/nid/me")).andRespond(
				withSuccess("{\"resultcode\":\"00\",\"response\":{\"nickname\":\"x\"}}", MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginUnavailableException.class);
	}

	@Test
	void tokenResponseToStringHidesAccessToken() {
		assertThat(new NaverOAuthClient.TokenResponse("tok-secret", null).toString()).doesNotContain("tok-secret");
	}

	@Test
	void missingStateIsFailureWithoutCallingProvider() {
		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginFailedException.class);
		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", " "))
			.isInstanceOf(SocialLoginFailedException.class);
		server.verify();
	}

	@Test
	void tokenEndpoint4xxIsFailure() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andRespond(withStatus(HttpStatus.BAD_REQUEST));

		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginFailedException.class);
	}

	@Test
	void tooManyRequestsIsUnavailable() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginUnavailableException.class)
			.hasMessageNotContaining(CODE);
	}

	@Test
	void serverErrorIsUnavailable() {
		server.expect(requestTo(AUTH + "/oauth2.0/token")).andRespond(withServerError());

		assertThatThrownBy(() -> client.fetchProfile(CODE, "http://localhost:5173/cb", "st-1"))
			.isInstanceOf(SocialLoginUnavailableException.class)
			.hasMessageNotContaining(SECRET)
			.hasNoCause();
	}

	@Test
	void availableOnlyWithClientIdAndSecret() {
		assertThat(client.isAvailable()).isTrue();
		assertThat(new NaverOAuthClient(builder, new AuthProperties.Provider("id", "", AUTH, API)).isAvailable())
			.isFalse();
		assertThat(new NaverOAuthClient(builder, new AuthProperties.Provider("", "s", AUTH, API)).isAvailable())
			.isFalse();
	}

}
