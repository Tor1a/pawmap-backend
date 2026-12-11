package com.pawmap.member.infrastructure;

import java.util.function.Supplier;

import com.pawmap.member.application.SocialLoginFailedException;
import com.pawmap.member.application.SocialLoginUnavailableException;

import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 제공자 호출의 오류를 로그인 예외로 바꾼다: 429를 뺀 4xx → 실패(401), 429·5xx·연결 오류 → 쓸 수 없음(503). 요청에는 인가 코드·토큰·시크릿이 들어 있으므로 예외 메시지·원인에 남기지 않는다.
 */
final class OAuthHttp {

	private OAuthHttp() {
	}

	static <T> T call(String providerName, Supplier<T> request) {
		try {
			return request.get();
		}
		catch (RestClientResponseException e) {
			int status = e.getStatusCode().value();
			// 429(요청 한도 초과)는 코드 문제가 아니라 제공자 쪽 일시 장애로 본다
			if (e.getStatusCode().is4xxClientError() && status != HttpStatus.TOO_MANY_REQUESTS.value()) {
				throw new SocialLoginFailedException(providerName + " 로그인 거부: HTTP " + status);
			}
			throw new SocialLoginUnavailableException(providerName + " 호출 실패: HTTP " + status);
		}
		catch (RestClientException e) {
			throw new SocialLoginUnavailableException(providerName + " 호출 실패: " + e.getClass().getSimpleName());
		}
	}

}
