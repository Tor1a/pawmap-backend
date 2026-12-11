package com.pawmap.member.presentation;

import java.util.Locale;

import com.pawmap.member.application.IssuedTokens;
import com.pawmap.member.application.LoginCommand;
import com.pawmap.member.application.SocialLoginService;
import com.pawmap.member.application.TokenService;
import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 소셜 로그인·토큰 갱신·로그아웃. 이 경로들은 보안 설정에서 공개이며 Bearer 토큰을 인증에 쓰지 않는다.
 */
@RestController
@RequestMapping("/api/auth")
class AuthController {

	private static final String BEARER_PREFIX = "bearer ";

	private final SocialLoginService socialLoginService;

	private final TokenService tokenService;

	private final RefreshCookies refreshCookies;

	AuthController(SocialLoginService socialLoginService, TokenService tokenService,
			@Value(RefreshCookies.SECURE_PROPERTY) boolean cookieSecure) {
		this.socialLoginService = socialLoginService;
		this.tokenService = tokenService;
		this.refreshCookies = new RefreshCookies(cookieSecure);
	}

	@PostMapping("/{provider}/login")
	ResponseEntity<LoginResponse> login(@PathVariable String provider, @Valid @RequestBody LoginRequest request) {
		IssuedTokens tokens = socialLoginService.login(
				new LoginCommand(provider, request.code(), request.redirectUri(), request.state()));
		return withTokens(tokens);
	}

	@PostMapping("/refresh")
	ResponseEntity<LoginResponse> refresh(
			@CookieValue(name = RefreshCookies.NAME, required = false) String refreshToken) {
		// 쿠키 없음·무효는 InvalidRefreshTokenException → AuthExceptionHandler가 401 + 쿠키 삭제
		return withTokens(tokenService.refresh(refreshToken));
	}

	/**
	 * 서명·만료가 유효한 Bearer 토큰이면 그 토큰을 무효로 두고, 쿠키가 있으면 폐기한다. 토큰이 없거나 이미 무효여도 204.
	 */
	@PostMapping("/logout")
	ResponseEntity<Void> logout(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@CookieValue(name = RefreshCookies.NAME, required = false) String refreshToken) {
		tokenService.logout(bearerTokenOrNull(authorization), refreshToken);
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookies.clear()).build();
	}

	private ResponseEntity<LoginResponse> withTokens(IssuedTokens tokens) {
		MemberSummaryResponse member = MemberSummaryResponse.from(tokens.member());
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, refreshCookies.issue(tokens.refreshToken()))
			.body(new LoginResponse(tokens.accessToken(), tokens.expiresInSeconds(), member));
	}

	private static String bearerTokenOrNull(String authorization) {
		if (authorization == null || !authorization.toLowerCase(Locale.ROOT).startsWith(BEARER_PREFIX)) {
			return null;
		}
		String token = authorization.substring(BEARER_PREFIX.length()).strip();
		return token.isEmpty() ? null : token;
	}

}
