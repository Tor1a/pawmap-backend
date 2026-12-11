package com.pawmap.member.infrastructure;

import com.pawmap.member.application.SocialLoginFailedException;
import com.pawmap.member.application.SocialLoginUnavailableException;
import com.pawmap.member.application.SocialProfile;
import com.pawmap.member.domain.SocialProvider;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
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

class KakaoOAuthClientTest {

	private static final String AUTH = "https://kauth.test";

	private static final String API = "https://kapi.test";

	private static final String SECRET = "kakao-client-secret-xyz";

	private static final String CODE = "auth-code-123";

	private final RestClient.Builder builder = RestClient.builder();

	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	private KakaoOAuthClient client(String secret) {
		return new KakaoOAuthClient(builder, new AuthProperties.Provider("rest-key", secret, AUTH, API));
	}

	@Test
	void exchangesCodeAndReadsProfile() {
		server.expect(requestTo(AUTH + "/oauth/token")).andExpect(method(HttpMethod.POST))
			.andExpect(header(HttpHeaders.CONTENT_TYPE, org.hamcrest.Matchers.startsWith("application/x-www-form-urlencoded")))
			.andExpect(content().formDataContains(java.util.Map.of("grant_type", "authorization_code", "client_id",
					"rest-key", "redirect_uri", "http://localhost:5173/cb", "code", CODE, "client_secret", SECRET)))
			.andRespond(withSuccess("{\"access_token\":\"tok-1\",\"token_type\":\"bearer\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(API + "/v2/user/me")).andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer tok-1"))
			.andRespond(withSuccess(
					"{\"id\":123456789012,\"properties\":{\"nickname\":\"옛닉\"},\"kakao_account\":{\"profile\":{\"nickname\":\"초코맘\"}}}",
					MediaType.APPLICATION_JSON));

		SocialProfile profile = client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null);

		assertThat(profile).isEqualTo(new SocialProfile(SocialProvider.KAKAO, "123456789012", "초코맘"));
		server.verify();
	}

	@Test
	void fallsBackToPropertiesNickname() {
		expectToken();
		server.expect(requestTo(API + "/v2/user/me"))
			.andRespond(withSuccess("{\"id\":7,\"properties\":{\"nickname\":\"옛닉\"}}", MediaType.APPLICATION_JSON));

		assertThat(client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isEqualTo(new SocialProfile(SocialProvider.KAKAO, "7", "옛닉"));
	}

	@Test
	void nicknameMayBeMissing() {
		expectToken();
		server.expect(requestTo(API + "/v2/user/me")).andRespond(withSuccess("{\"id\":7}", MediaType.APPLICATION_JSON));

		assertThat(client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null).nickname()).isNull();
	}

	@Test
	void blankClientSecretIsOmittedFromForm() {
		server.expect(requestTo(AUTH + "/oauth/token")).andExpect(request -> {
			String body = ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString();
			assertThat(body).contains("client_id=rest-key").doesNotContain("client_secret");
		}).andRespond(withSuccess("{\"access_token\":\"tok-1\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(API + "/v2/user/me")).andRespond(withSuccess("{\"id\":7}", MediaType.APPLICATION_JSON));

		client("").fetchProfile(CODE, "http://localhost:5173/cb", null);
		server.verify();
	}

	@Test
	void tokenEndpoint4xxIsFailure() {
		server.expect(requestTo(AUTH + "/oauth/token")).andRespond(withStatus(org.springframework.http.HttpStatus.UNAUTHORIZED)
			.body("{\"error\":\"invalid_grant\"}").contentType(MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginFailedException.class)
			.hasMessageNotContaining(CODE)
			.hasMessageNotContaining(SECRET)
			.hasNoCause();
	}

	@Test
	void userInfo4xxIsFailure() {
		expectToken();
		server.expect(requestTo(API + "/v2/user/me")).andRespond(withStatus(org.springframework.http.HttpStatus.UNAUTHORIZED));

		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginFailedException.class)
			.hasMessageNotContaining("tok-1");
	}

	@Test
	void tooManyRequestsIsUnavailable() {
		server.expect(requestTo(AUTH + "/oauth/token"))
			.andRespond(withStatus(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginUnavailableException.class)
			.hasMessageNotContaining(CODE)
			.hasMessageNotContaining(SECRET);
	}

	@Test
	void serverErrorIsUnavailable() {
		server.expect(requestTo(AUTH + "/oauth/token")).andRespond(withServerError());

		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginUnavailableException.class)
			.hasMessageNotContaining(CODE)
			.hasMessageNotContaining(SECRET)
			.hasNoCause();
	}

	@Test
	void connectionFailureIsUnavailable() {
		server.expect(requestTo(AUTH + "/oauth/token")).andRespond(request -> {
			throw new java.io.IOException("connection refused " + CODE);
		});

		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginUnavailableException.class)
			.hasMessageNotContaining(CODE)
			.hasNoCause();
	}

	@Test
	void malformedSuccessBodiesAreUnavailable() {
		server.expect(requestTo(AUTH + "/oauth/token")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginUnavailableException.class);

		server.reset();
		expectToken();
		server.expect(requestTo(API + "/v2/user/me")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
		assertThatThrownBy(() -> client(SECRET).fetchProfile(CODE, "http://localhost:5173/cb", null))
			.isInstanceOf(SocialLoginUnavailableException.class);
	}

	@Test
	void tokenResponseToStringHidesAccessToken() {
		assertThat(new KakaoOAuthClient.TokenResponse("tok-secret").toString()).doesNotContain("tok-secret");
	}

	@Test
	void availableOnlyWithClientId() {
		assertThat(client(SECRET).isAvailable()).isTrue();
		assertThat(new KakaoOAuthClient(builder, new AuthProperties.Provider("", "s", AUTH, API)).isAvailable()).isFalse();
		assertThat(new KakaoOAuthClient(builder, new AuthProperties.Provider(null, null, AUTH, API)).isAvailable())
			.isFalse();
	}

	private void expectToken() {
		server.expect(requestTo(AUTH + "/oauth/token"))
			.andRespond(withSuccess("{\"access_token\":\"tok-1\"}", MediaType.APPLICATION_JSON));
	}

}
