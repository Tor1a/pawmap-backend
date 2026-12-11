package com.pawmap.member.presentation;

import com.pawmap.member.application.RefreshTokenStore;

import org.springframework.http.ResponseCookie;

/**
 * 리프레시 토큰 쿠키({@value #NAME}) 만들기.
 * <p>
 * HttpOnly(스크립트 접근 차단), {@code Path=/api/auth}(인증 API에만 전송), {@code SameSite=Lax}(다른 사이트의 POST에 실리지 않음 —
 * CSRF 보호를 끈 대신), Secure는 {@code pawmap.auth.cookie-secure}.
 */
final class RefreshCookies {

	static final String NAME = "pawmap_refresh";

	/** 쿠키 Secure 설정 주입식. 운영 기본은 true. */
	static final String SECURE_PROPERTY = "${pawmap.auth.cookie-secure:true}";

	private static final String PATH = "/api/auth";

	private final boolean secure;

	RefreshCookies(boolean secure) {
		this.secure = secure;
	}

	/** 새 리프레시 토큰을 14일 동안 담는 {@code Set-Cookie} 값. */
	String issue(String refreshToken) {
		return base(refreshToken).maxAge(RefreshTokenStore.REFRESH_TOKEN_TTL).build().toString();
	}

	/** 브라우저의 리프레시 쿠키를 지우는 {@code Set-Cookie} 값 ({@code Max-Age=0}). */
	String clear() {
		return base("").maxAge(0).build().toString();
	}

	private ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure).path(PATH).sameSite("Lax");
	}

}
