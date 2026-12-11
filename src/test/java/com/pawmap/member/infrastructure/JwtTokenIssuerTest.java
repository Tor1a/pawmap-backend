package com.pawmap.member.infrastructure;

import java.time.Duration;
import java.time.Instant;

import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenIssuerTest {

	private static final String SECRET = "unit-test-jwt-secret-0123456789-abcdef";

	private final JwtTokenIssuer issuer = new JwtTokenIssuer(SECRET);

	private static NimbusJwtDecoder decoder(String secret) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(JwtTokenIssuer.secretKey(secret)).build();
		// 만료 검증은 이 테스트의 관심이 아니다 (고정 시각으로 발급하므로 끈다)
		decoder.setJwtValidator(jwt -> OAuth2TokenValidatorResult.success());
		return decoder;
	}

	@Test
	void issuedTokenCarriesMemberRoleAndExpiresIn15Minutes() {
		Instant now = Instant.parse("2026-12-10T00:00:00Z");

		String token = issuer.issueAccessToken(new MemberId(42), MemberRole.USER, 3, now);
		Jwt jwt = decoder(SECRET).decode(token);

		assertThat(jwt.getSubject()).isEqualTo("42");
		assertThat(jwt.getClaimAsString("role")).isEqualTo("USER");
		assertThat(((Number) jwt.getClaim("gen")).longValue()).isEqualTo(3);
		assertThat(jwt.getId()).isNotBlank();
		assertThat(jwt.getIssuedAt()).isEqualTo(now);
		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).hasSeconds(900);
	}

	@Test
	void eachTokenHasDistinctJti() {
		Instant now = Instant.parse("2026-12-10T00:00:00Z");

		String first = issuer.issueAccessToken(new MemberId(1), MemberRole.USER, 3, now);
		String second = issuer.issueAccessToken(new MemberId(1), MemberRole.USER, 3, now);

		assertThat(decoder(SECRET).decode(first).getId()).isNotEqualTo(decoder(SECRET).decode(second).getId());
	}

	@Test
	void otherSecretCannotVerify() {
		String token = issuer.issueAccessToken(new MemberId(42), MemberRole.ADMIN, 0, Instant.now());

		assertThatThrownBy(() -> decoder("another-secret-0123456789-abcdefghijkl").decode(token))
			.isInstanceOf(JwtException.class);
	}

}
