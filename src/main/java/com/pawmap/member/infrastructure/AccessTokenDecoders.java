package com.pawmap.member.infrastructure;

import java.time.Duration;

import com.pawmap.member.application.AccessTokenDenylist;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * 액세스 토큰(HS256 JWT) 디코더.
 * <p>
 * 만료 시각 허용 오차는 0이다: 기본값(60초)을 쓰면 무효 목록 키가 {@code exp}에 사라진 뒤에도 로그아웃한 토큰이 최대 60초 동안 다시 통과한다.
 */
final class AccessTokenDecoders {

	private AccessTokenDecoders() {
	}

	/**
	 * API 인증용: 서명 + 만료(오차 0) + 무효 목록·필수 클레임({@link DenylistJwtValidator}).
	 */
	static NimbusJwtDecoder forAuthentication(String jwtSecret, AccessTokenDenylist denylist) {
		return build(jwtSecret,
				new DelegatingOAuth2TokenValidator<>(strictTimestamp(), new DenylistJwtValidator(denylist)));
	}

	/**
	 * 로그아웃용: 서명 + 만료(오차 0)만. 무효 목록 저장소 장애가 "무효로 둘 토큰 읽기"를 막지 않게 한다.
	 */
	static NimbusJwtDecoder signatureAndExpiryOnly(String jwtSecret) {
		return build(jwtSecret, strictTimestamp());
	}

	private static OAuth2TokenValidator<Jwt> strictTimestamp() {
		return new JwtTimestampValidator(Duration.ZERO);
	}

	private static NimbusJwtDecoder build(String jwtSecret, OAuth2TokenValidator<Jwt> validator) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(JwtTokenIssuer.secretKey(jwtSecret))
			.macAlgorithm(MacAlgorithm.HS256)
			.build();
		decoder.setJwtValidator(validator);
		return decoder;
	}

}
