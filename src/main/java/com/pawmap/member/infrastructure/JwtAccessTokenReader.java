package com.pawmap.member.infrastructure;

import java.util.Optional;

import com.pawmap.member.application.AccessTokenReader;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * 서명·만료만 확인하는 디코더로 액세스 토큰의 {@code jti}·{@code exp}를 읽는다.
 */
class JwtAccessTokenReader implements AccessTokenReader {

	private final JwtDecoder decoder;

	JwtAccessTokenReader(JwtDecoder signatureAndExpiryOnlyDecoder) {
		this.decoder = signatureAndExpiryOnlyDecoder;
	}

	@Override
	public Optional<AccessTokenClaims> read(String accessToken) {
		try {
			Jwt jwt = decoder.decode(accessToken);
			if (jwt.getId() == null || jwt.getExpiresAt() == null) {
				return Optional.empty();
			}
			return Optional.of(new AccessTokenClaims(jwt.getId(), jwt.getExpiresAt()));
		}
		catch (JwtException e) {
			// 위조·만료 토큰은 무효로 둘 필요가 없다. 토큰 값은 남기지 않는다
			return Optional.empty();
		}
	}

}
