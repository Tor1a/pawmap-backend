package com.pawmap.member.infrastructure;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.pawmap.member.application.SocialLoginUnavailableException;
import com.pawmap.member.application.SocialOAuthClient;
import com.pawmap.member.application.SocialProfile;
import com.pawmap.member.domain.SocialProvider;

import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * 카카오 로그인: 인가 코드 → 액세스 토큰 → 사용자 정보.
 */
public class KakaoOAuthClient implements SocialOAuthClient {

	private static final String NAME = "카카오";

	private final RestClient restClient;

	private final AuthProperties.Provider properties;

	public KakaoOAuthClient(RestClient.Builder builder, AuthProperties.Provider properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	@Override
	public SocialProvider provider() {
		return SocialProvider.KAKAO;
	}

	@Override
	public boolean isAvailable() {
		return properties.clientId() != null && !properties.clientId().isBlank();
	}

	@Override
	public SocialProfile fetchProfile(String code, String redirectUri, String stateOrNull) {
		return OAuthHttp.call(NAME, () -> {
			MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
			form.add("grant_type", "authorization_code");
			form.add("client_id", properties.clientId());
			form.add("redirect_uri", redirectUri);
			form.add("code", code);
			if (properties.clientSecret() != null && !properties.clientSecret().isBlank()) {
				form.add("client_secret", properties.clientSecret());
			}
			TokenResponse token = restClient.post()
				.uri(properties.authBaseUrl() + "/oauth/token")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(TokenResponse.class);
			if (token == null || token.accessToken() == null || token.accessToken().isBlank()) {
				throw new SocialLoginUnavailableException("카카오 토큰 응답 형식이 올바르지 않습니다");
			}
			UserResponse user = restClient.get()
				.uri(properties.apiBaseUrl() + "/v2/user/me")
				.headers(headers -> headers.setBearerAuth(token.accessToken()))
				.retrieve()
				.body(UserResponse.class);
			if (user == null || user.id() == null) {
				throw new SocialLoginUnavailableException("카카오 사용자 정보 응답 형식이 올바르지 않습니다");
			}
			return new SocialProfile(SocialProvider.KAKAO, String.valueOf(user.id()), user.nickname());
		});
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record TokenResponse(@JsonProperty("access_token") String accessToken) {

		@Override
		public String toString() {
			return "TokenResponse[]";
		}

	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record UserResponse(Long id, Properties properties, @JsonProperty("kakao_account") Account kakaoAccount) {

		String nickname() {
			if (kakaoAccount != null && kakaoAccount.profile() != null && hasText(kakaoAccount.profile().nickname())) {
				return kakaoAccount.profile().nickname();
			}
			return properties != null && hasText(properties.nickname()) ? properties.nickname() : null;
		}

		private static boolean hasText(String value) {
			return value != null && !value.isBlank();
		}

	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Properties(String nickname) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Account(Profile profile) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Profile(String nickname) {
	}

}
