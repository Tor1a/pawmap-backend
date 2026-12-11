package com.pawmap.member.infrastructure;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.pawmap.member.application.TokenIssuer;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * HS256으로 서명한 JWT 액세스 토큰 발급기.
 */
public class JwtTokenIssuer implements TokenIssuer {

	/** 회원 토큰 세대 클레임. */
	static final String GENERATION_CLAIM = "gen";

	private final JwtEncoder encoder;

	public JwtTokenIssuer(String jwtSecret) {
		this.encoder = NimbusJwtEncoder.withSecretKey(secretKey(jwtSecret)).build();
	}

	/**
	 * 발급·검증이 같은 키를 쓰도록 시크릿에서 HS256 키를 만든다.
	 */
	public static SecretKey secretKey(String jwtSecret) {
		return new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Override
	public String issueAccessToken(MemberId memberId, MemberRole role, long generation, Instant now) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(String.valueOf(memberId.value()))
			.claim("role", role.name())
			.claim(GENERATION_CLAIM, generation)
			.id(UUID.randomUUID().toString())
			.issuedAt(now)
			.expiresAt(now.plus(ACCESS_TOKEN_TTL))
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

}
