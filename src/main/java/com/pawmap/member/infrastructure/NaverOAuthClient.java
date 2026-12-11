package com.pawmap.member.infrastructure;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.pawmap.member.application.SocialLoginFailedException;
import com.pawmap.member.application.SocialLoginUnavailableException;
import com.pawmap.member.application.SocialOAuthClient;
import com.pawmap.member.application.SocialProfile;
import com.pawmap.member.domain.SocialProvider;

import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * 네이버 로그인: 인가 코드 + state → 액세스 토큰 → 사용자 정보.
 */
public class NaverOAuthClient implements SocialOAuthClient {

	private static final String NAME = "네이버";

	private final RestClient restClient;

	private final AuthProperties.Provider properties;

	public NaverOAuthClient(RestClient.Builder builder, AuthProperties.Provider properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	@Override
	public SocialProvider provider() {
		return SocialProvider.NAVER;
	}

	@Override
	public boolean isAvailable() {
		return hasText(properties.clientId()) && hasText(properties.clientSecret());
	}

	@Override
	public SocialProfile fetchProfile(String code, String redirectUri, String stateOrNull) {
		if (!hasText(stateOrNull)) {
			throw new SocialLoginFailedException("네이버 로그인에는 state가 필요합니다");
		}
		return OAuthHttp.call(NAME, () -> {
			MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
			form.add("grant_type", "authorization_code");
			form.add("client_id", properties.clientId());
			form.add("client_secret", properties.clientSecret());
			form.add("code", code);
			form.add("state", stateOrNull);
			TokenResponse token = restClient.post()
				.uri(properties.authBaseUrl() + "/oauth2.0/token")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(TokenResponse.class);
			// 네이버는 코드가 틀려도 200에 error 필드로 알려 준다
			if (token != null && token.error() != null) {
				throw new SocialLoginFailedException("네이버 토큰 교환이 거부되었습니다");
			}
			if (token == null || !hasText(token.accessToken())) {
				throw new SocialLoginUnavailableException("네이버 토큰 응답 형식이 올바르지 않습니다");
			}
			UserResponse user = restClient.get()
				.uri(properties.apiBaseUrl() + "/v1/nid/me")
				.headers(headers -> headers.setBearerAuth(token.accessToken()))
				.retrieve()
				.body(UserResponse.class);
			if (user == null || user.resultcode() == null) {
				throw new SocialLoginUnavailableException("네이버 사용자 정보 응답 형식이 올바르지 않습니다");
			}
			if (!"00".equals(user.resultcode())) {
				throw new SocialLoginFailedException("네이버 사용자 정보 조회가 거부되었습니다");
			}
			if (user.response() == null || !hasText(user.response().id())) {
				throw new SocialLoginUnavailableException("네이버 사용자 정보 응답 형식이 올바르지 않습니다");
			}
			return new SocialProfile(SocialProvider.NAVER, user.response().id(), user.response().nickname());
		});
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record TokenResponse(@JsonProperty("access_token") String accessToken, String error) {

		@Override
		public String toString() {
			return "TokenResponse[error=" + error + "]";
		}

	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record UserResponse(String resultcode, Response response) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Response(String id, String nickname) {
	}

}
