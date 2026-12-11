package com.pawmap.member.presentation;

import com.pawmap.member.application.AuthUnavailableException;
import com.pawmap.member.application.InvalidRedirectUriException;
import com.pawmap.member.application.InvalidRefreshTokenException;
import com.pawmap.member.application.MemberSuspendedException;
import com.pawmap.member.application.SocialLoginFailedException;
import com.pawmap.member.application.SocialLoginUnavailableException;
import com.pawmap.member.application.UnsupportedSocialProviderException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 인증 예외 → ProblemDetail. 예외 메시지 대신 고정 문구를 써서 내부 사정·비밀값이 응답에 섞이지 않게 한다.
 */
@RestControllerAdvice
class AuthExceptionHandler {

	private final RefreshCookies refreshCookies;

	AuthExceptionHandler(@Value(RefreshCookies.SECURE_PROPERTY) boolean cookieSecure) {
		this.refreshCookies = new RefreshCookies(cookieSecure);
	}

	@ExceptionHandler(UnsupportedSocialProviderException.class)
	ProblemDetail handleUnsupportedProvider() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "지원하지 않는 로그인 제공자입니다");
	}

	@ExceptionHandler(InvalidRedirectUriException.class)
	ProblemDetail handleInvalidRedirectUri() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "허용되지 않은 redirectUri입니다");
	}

	@ExceptionHandler(SocialLoginFailedException.class)
	ProblemDetail handleSocialLoginFailed() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "소셜 로그인에 실패했습니다. 다시 시도해 주세요");
	}

	/** 쓸 수 없는 리프레시 쿠키는 브라우저에서도 지운다. */
	@ExceptionHandler(InvalidRefreshTokenException.class)
	ResponseEntity<ProblemDetail> handleInvalidRefreshToken() {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
			.header(HttpHeaders.SET_COOKIE, refreshCookies.clear())
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"));
	}

	@ExceptionHandler(MemberSuspendedException.class)
	ProblemDetail handleMemberSuspended() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "정지된 회원입니다");
	}

	@ExceptionHandler(SocialLoginUnavailableException.class)
	ProblemDetail handleSocialLoginUnavailable() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "지금은 이 방법으로 로그인할 수 없습니다");
	}

	@ExceptionHandler(AuthUnavailableException.class)
	ProblemDetail handleAuthUnavailable() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "인증 서비스를 잠시 쓸 수 없습니다");
	}

}
