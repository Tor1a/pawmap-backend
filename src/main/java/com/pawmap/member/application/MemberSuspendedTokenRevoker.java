package com.pawmap.member.application;

import com.pawmap.member.domain.MemberSuspended;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원 정지가 커밋된 뒤 리프레시 토큰 전부 폐기 + 토큰 세대 올림을 한 번 더 한다 (최선 노력).
 * <p>
 * 정지 유스케이스가 커밋 전에 이미 한 번 했으므로, 이것은 그 사이(커밋 전 무효화 ~ 커밋)에 발급된 토큰을 막기 위한 것이다. 실패해도 정지는 이미
 * 커밋됐고 로그인·갱신은 회원 상태로 막히므로, 예외 클래스 이름만 남긴다.
 */
@Component
class MemberSuspendedTokenRevoker {

	private static final Logger log = LoggerFactory.getLogger(MemberSuspendedTokenRevoker.class);

	private final TokenService tokenService;

	MemberSuspendedTokenRevoker(TokenService tokenService) {
		this.tokenService = tokenService;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void on(MemberSuspended event) {
		try {
			tokenService.revokeAll(event.memberId());
		}
		catch (RuntimeException e) {
			log.warn("정지 회원 {}의 커밋 후 토큰 무효화 실패: {}", event.memberId().value(), e.getClass().getSimpleName());
		}
	}

}
