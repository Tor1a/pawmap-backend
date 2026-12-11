package com.pawmap.member.presentation;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import static org.mockito.Mockito.mock;

/**
 * {@code @WebMvcTest} 슬라이스용 보안 설정. 슬라이스는 {@code @Configuration}을 읽지 않으므로 실제 {@link SecurityConfig}를 가져오고,
 * 그 의존 빈(JWT 디코더)은 mock으로 채운다. 공개 경로 테스트는 토큰을 쓰지 않으므로 mock이 호출되지 않는다.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(SecurityConfig.class)
public class WebMvcSecurityTestConfiguration {

	@Bean
	JwtDecoder jwtDecoder() {
		return mock(JwtDecoder.class);
	}

}
