package com.pawmap.member.infrastructure;

import java.time.Duration;
import java.time.Instant;

import com.pawmap.member.application.AccessTokenDenylist;
import com.pawmap.member.application.AuthUnavailableException;
import com.pawmap.member.application.TokenIssuer;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class AccessTokenDecodersTest {

	private static final String SECRET = "test-only-jwt-secret-0123456789-abcdefghij";

	private final JwtTokenIssuer issuer = new JwtTokenIssuer(SECRET);

	private final AccessTokenDenylist denylist = mock(AccessTokenDenylist.class);

	private final JwtDecoder decoder = AccessTokenDecoders.forAuthentication(SECRET, denylist);

	private String tokenExpiringIn(Duration untilExpiry) {
		Instant issuedAt = Instant.now().plus(untilExpiry).minus(TokenIssuer.ACCESS_TOKEN_TTL);
		return issuer.issueAccessToken(new MemberId(1), MemberRole.USER, 2, issuedAt);
	}

	@Test
	void acceptsValidToken() {
		assertThat(decoder.decode(tokenExpiringIn(Duration.ofMinutes(5))).getSubject()).isEqualTo("1");
	}

	@Test
	void noClockSkewAfterExpiry() {
		// 기본 60초 허용 오차였다면 통과했을 토큰: 무효 목록 키는 exp에 사라지므로 오차 없이 거부해야 한다
		assertThatThrownBy(() -> decoder.decode(tokenExpiringIn(Duration.ofSeconds(-1))))
			.isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> decoder.decode(tokenExpiringIn(Duration.ofSeconds(-30))))
			.isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> AccessTokenDecoders.signatureAndExpiryOnly(SECRET)
			.decode(tokenExpiringIn(Duration.ofSeconds(-1)))).isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsDeniedJtiAndOlderGeneration() {
		given(denylist.isDenied(anyString())).willReturn(true);
		assertThatThrownBy(() -> decoder.decode(tokenExpiringIn(Duration.ofMinutes(5))))
			.isInstanceOf(JwtException.class);

		given(denylist.isDenied(anyString())).willReturn(false);
		given(denylist.currentGeneration(any())).willReturn(2L);
		assertThat(decoder.decode(tokenExpiringIn(Duration.ofMinutes(5)))).isNotNull();
		given(denylist.currentGeneration(any())).willReturn(3L);
		assertThatThrownBy(() -> decoder.decode(tokenExpiringIn(Duration.ofMinutes(5))))
			.isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsTokenWithoutGenerationClaim() {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject("1")
			.claim("role", "USER")
			.id("jti-1")
			.issuedAt(now)
			.expiresAt(now.plus(Duration.ofMinutes(5)))
			.build();
		String token = NimbusJwtEncoder.withSecretKey(JwtTokenIssuer.secretKey(SECRET))
			.build()
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();

		assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsWhenDenylistIsUnavailable() {
		given(denylist.isDenied(anyString())).willThrow(new AuthUnavailableException("down", new RuntimeException()));

		assertThatThrownBy(() -> decoder.decode(tokenExpiringIn(Duration.ofMinutes(5))))
			.isInstanceOf(JwtException.class);
	}

	@Test
	void signatureAndExpiryOnlyIgnoresDenylist() {
		given(denylist.isDenied(anyString())).willReturn(true);

		assertThat(AccessTokenDecoders.signatureAndExpiryOnly(SECRET).decode(tokenExpiringIn(Duration.ofMinutes(5))))
			.isNotNull();
	}

}
