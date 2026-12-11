package com.pawmap.member.infrastructure;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * 인증 설정 ({@code pawmap.auth.*}).
 * <p>
 * JWT 시크릿은 필수이며 32바이트(HS256 키 길이) 이상이어야 한다. 모자라면 기동을 멈춘다. 시크릿 값은 예외 메시지·{@code toString} 에
 * 남기지 않는다.
 *
 * @param jwtSecret 액세스 토큰 서명용 HMAC 시크릿
 * @param allowedRedirectUris 소셜 로그인 redirectUri 허용 목록
 * @param cookieSecure 리프레시 쿠키에 Secure를 붙일지 (운영 true)
 * @param kakao 카카오 로그인 앱 키
 * @param naver 네이버 로그인 앱 키
 */
@ConfigurationProperties("pawmap.auth")
public record AuthProperties(String jwtSecret, List<String> allowedRedirectUris, boolean cookieSecure, Provider kakao,
		Provider naver) {

	static final int MIN_JWT_SECRET_BYTES = 32;

	static final String KAKAO_AUTH_URL = "https://kauth.kakao.com";

	static final String KAKAO_API_URL = "https://kapi.kakao.com";

	static final String NAVER_AUTH_URL = "https://nid.naver.com";

	static final String NAVER_API_URL = "https://openapi.naver.com";

	public AuthProperties {
		if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
			throw new IllegalStateException("pawmap.auth.jwt-secret(JWT_SECRET)은 32바이트 이상이어야 합니다");
		}
		allowedRedirectUris = allowedRedirectUris == null ? List.of()
				: allowedRedirectUris.stream().filter(uri -> uri != null && !uri.isBlank()).map(String::strip).toList();
		kakao = (kakao == null ? new Provider(null, null) : kakao).withDefaultUrls(KAKAO_AUTH_URL, KAKAO_API_URL);
		naver = (naver == null ? new Provider(null, null) : naver).withDefaultUrls(NAVER_AUTH_URL, NAVER_API_URL);
	}

	@Override
	public String toString() {
		return "AuthProperties[allowedRedirectUris=" + allowedRedirectUris + ", cookieSecure=" + cookieSecure + ", kakao="
				+ kakao + ", naver=" + naver + "]";
	}

	/**
	 * 소셜 로그인 제공자 앱 키와 호출 주소.
	 *
	 * @param authBaseUrl 토큰 교환 서버 주소 (비우면 제공자 기본값, 테스트에서만 바꾼다)
	 * @param apiBaseUrl 사용자 정보 서버 주소 (비우면 제공자 기본값, 테스트에서만 바꾼다)
	 */
	public record Provider(String clientId, String clientSecret, String authBaseUrl, String apiBaseUrl) {

		@ConstructorBinding
		public Provider {
		}

		public Provider(String clientId, String clientSecret) {
			this(clientId, clientSecret, null, null);
		}

		Provider withDefaultUrls(String defaultAuthBaseUrl, String defaultApiBaseUrl) {
			return new Provider(clientId, clientSecret, isBlank(authBaseUrl) ? defaultAuthBaseUrl : authBaseUrl,
					isBlank(apiBaseUrl) ? defaultApiBaseUrl : apiBaseUrl);
		}

		private static boolean isBlank(String value) {
			return value == null || value.isBlank();
		}

		@Override
		public String toString() {
			return "Provider[clientId=" + clientId + "]";
		}

	}

}
