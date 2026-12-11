package com.pawmap.member.infrastructure;

import java.time.Clock;

import com.pawmap.member.application.AccessTokenDenylist;
import com.pawmap.member.application.AccessTokenReader;
import com.pawmap.member.application.RefreshTokenStore;
import com.pawmap.member.application.TokenIssuer;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
class AuthConfiguration {

	@Bean
	TokenIssuer tokenIssuer(AuthProperties properties) {
		return new JwtTokenIssuer(properties.jwtSecret());
	}

	/**
	 * API 인증용 디코더: 서명, 만료(오차 0), 무효 목록·필수 클레임. 보안 설정(presentation)이 이 빈을 쓴다.
	 */
	@Bean
	JwtDecoder jwtDecoder(AuthProperties properties, AccessTokenDenylist accessTokenDenylist) {
		return AccessTokenDecoders.forAuthentication(properties.jwtSecret(), accessTokenDenylist);
	}

	@Bean
	AccessTokenReader accessTokenReader(AuthProperties properties) {
		return new JwtAccessTokenReader(AccessTokenDecoders.signatureAndExpiryOnly(properties.jwtSecret()));
	}

	@Bean
	RefreshTokenStore refreshTokenStore(StringRedisTemplate redis, Clock clock) {
		return new RedisRefreshTokenStore(redis, clock);
	}

	@Bean
	AccessTokenDenylist accessTokenDenylist(StringRedisTemplate redis, Clock clock) {
		return new RedisAccessTokenDenylist(redis, clock);
	}

}
