package com.pawmap.member.application;

import java.time.Instant;

import com.pawmap.member.domain.MemberId;

/**
 * 만료 전에 무효로 만든 액세스 토큰 확인 포트.
 * <ul>
 * <li>토큰 단위: 로그아웃한 토큰의 {@code jti}.</li>
 * <li>회원 단위: 토큰 세대. 액세스 토큰은 발급 때의 세대({@code gen} 클레임)를 담고, 세대가 오르면(정지·재사용 감지 등,
 * {@link RefreshTokenStore#revokeAllAndBumpGeneration}) 그보다 낮은 세대의 토큰은 모두 무효다.</li>
 * </ul>
 * 저장소에 닿지 못하면(연결 실패 등) {@link AuthUnavailableException} 을 던진다. 검증하는 쪽은 이 예외를 "거부"로 다뤄야 한다.
 */
public interface AccessTokenDenylist {

	/** {@code jti} 토큰을 {@code until}(그 토큰의 만료 시각)까지 무효로 둔다. 이미 지난 시각이면 아무것도 하지 않는다. */
	void deny(String jti, Instant until);

	boolean isDenied(String jti);

	/** 회원의 현재 토큰 세대. 한 번도 오르지 않았으면 0. */
	long currentGeneration(MemberId memberId);

}
