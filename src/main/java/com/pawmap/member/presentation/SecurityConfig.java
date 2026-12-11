package com.pawmap.member.presentation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

import com.pawmap.member.application.AuthenticatedMember;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * 보안 설정: 세션 없는 JWT 리소스 서버.
 * <ul>
 * <li>공개: 장소·지명 조회(GET·HEAD), 인증 API(POST {@code /api/auth/**}), 헬스 체크. 공개 경로는 Bearer 토큰을 아예 읽지 않는다 — 만료·위조
 * 토큰이나 무효 목록 저장소 장애가 공개 조회를 막지 않게 하기 위해서다.</li>
 * <li>그 밖은 인증 필요. 액세스 토큰 검증(서명·만료·무효 목록)은 member infrastructure의 {@link JwtDecoder} 빈이 한다.</li>
 * <li>CSRF 보호는 끈다: 인증은 Authorization 헤더로 하고, 쿠키는 리프레시 쿠키뿐이며 {@code SameSite=Lax} +
 * {@code Path=/api/auth}로 다른 사이트 요청에 실리지 않는다.</li>
 * <li>401·403은 ProblemDetail JSON으로 응답한다.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

	private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();

	static final RequestMatcher PUBLIC = new OrRequestMatcher(PATHS.matcher(HttpMethod.GET, "/api/places/**"),
			PATHS.matcher(HttpMethod.HEAD, "/api/places/**"), PATHS.matcher(HttpMethod.GET, "/api/locations/**"),
			PATHS.matcher(HttpMethod.HEAD, "/api/locations/**"), PATHS.matcher(HttpMethod.POST, "/api/auth/**"),
			PATHS.matcher(HttpMethod.GET, "/actuator/health"), PATHS.matcher(HttpMethod.GET, "/actuator/health/**"));

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
		AuthenticationEntryPoint entryPoint = problemEntryPoint();
		AccessDeniedHandler accessDeniedHandler = problemAccessDeniedHandler();
		http.csrf(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.requestCache(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// ERROR 디스패치(/error)는 이미 인가를 거친 요청의 오류 응답이라 막지 않는다 (막으면 공개 API의 500이 401로 바뀐다)
			.authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ERROR)
				.permitAll()
				.requestMatchers(PUBLIC)
				.permitAll()
				.anyRequest()
				.authenticated())
			.oauth2ResourceServer(resourceServer -> resourceServer.bearerTokenResolver(publicPathsIgnoredResolver())
				.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler)
				.jwt(jwt -> jwt.decoder(jwtDecoder)
					.jwtAuthenticationConverter(SecurityConfig::toAuthentication)))
			.exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler));
		return http.build();
	}

	/**
	 * JWT → {@link AuthenticatedMember} 인증 주체, 권한 {@code ROLE_USER}/{@code ROLE_ADMIN}.
	 */
	static AbstractAuthenticationToken toAuthentication(Jwt jwt) {
		// 클레임 형식(숫자 sub, 알려진 role)은 디코더의 검증기가 이미 확인했다
		String role = jwt.getClaimAsString("role");
		long memberId;
		try {
			memberId = Long.parseLong(jwt.getSubject());
		}
		catch (RuntimeException e) {
			throw new InvalidBearerTokenException("필수 클레임이 잘못된 토큰입니다");
		}
		if (role == null || role.isBlank()) {
			throw new InvalidBearerTokenException("필수 클레임이 잘못된 토큰입니다");
		}
		return new MemberAuthentication(new AuthenticatedMember(memberId, role),
				List.of(new SimpleGrantedAuthority("ROLE_" + role)));
	}

	private static BearerTokenResolver publicPathsIgnoredResolver() {
		DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
		return request -> PUBLIC.matches(request) ? null : delegate.resolve(request);
	}

	private static AuthenticationEntryPoint problemEntryPoint() {
		BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
		return (request, response, exception) -> {
			// WWW-Authenticate 헤더는 표준 구현에 맡기고 본문만 ProblemDetail로 쓴다
			bearer.commence(request, response, exception);
			writeProblem(response, HttpStatus.UNAUTHORIZED, "인증이 필요합니다");
		};
	}

	private static AccessDeniedHandler problemAccessDeniedHandler() {
		BearerTokenAccessDeniedHandler bearer = new BearerTokenAccessDeniedHandler();
		return (request, response, exception) -> {
			bearer.handle(request, response, exception);
			writeProblem(response, HttpStatus.FORBIDDEN, "권한이 없습니다");
		};
	}

	private static void writeProblem(HttpServletResponse response, HttpStatus status, String detail)
			throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		// detail은 고정 문구라 이스케이프가 필요 없다
		response.getWriter()
			.write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase() + "\",\"status\":" + status.value()
					+ ",\"detail\":\"" + detail + "\"}");
	}

	/**
	 * 인증된 회원. 토큰 원문은 들고 있지 않는다.
	 */
	static final class MemberAuthentication extends AbstractAuthenticationToken {

		private final AuthenticatedMember member;

		MemberAuthentication(AuthenticatedMember member, Collection<? extends GrantedAuthority> authorities) {
			super(authorities);
			this.member = member;
			setAuthenticated(true);
		}

		@Override
		public Object getCredentials() {
			return null;
		}

		@Override
		public AuthenticatedMember getPrincipal() {
			return member;
		}

	}

}
