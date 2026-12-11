package com.pawmap.member.application;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import com.pawmap.member.domain.MemberId;

/**
 * 리프레시 토큰 저장소 포트. 토큰 원문이 아니라 SHA-256 해시만 다룬다.
 * <p>
 * 저장소에 닿지 못하면(연결 실패 등) {@link AuthUnavailableException} 을 던진다.
 */
public interface RefreshTokenStore {

	/** 리프레시 토큰 유효 시간. */
	Duration REFRESH_TOKEN_TTL = Duration.ofDays(14);

	void save(String tokenHash, MemberId memberId, Instant expiresAt);

	/**
	 * 옛 토큰을 "사용됨"으로 바꾸고 새 토큰을 같은 회원으로 저장한다. 원자적으로 한 번에 처리한다.
	 * <ul>
	 * <li>옛 토큰이 없으면(만료·폐기·위조) {@link RotationResult.Unknown}</li>
	 * <li>옛 토큰이 이미 사용됐으면 아무것도 바꾸지 않고 {@link RotationResult.Reused}</li>
	 * <li>아니면 {@link RotationResult.Rotated}. 새 토큰은 {@code now}+{@link #REFRESH_TOKEN_TTL} 까지 유효하다.</li>
	 * </ul>
	 */
	RotationResult rotate(String oldHash, String newHash, Instant now);

	/**
	 * 토큰 상태를 바꾸지 않고 읽는다.
	 * @return 없으면(만료·폐기·위조) 빈 값
	 */
	Optional<StoredRefreshToken> find(String tokenHash);

	/**
	 * 토큰 하나를 폐기한다 (로그아웃). 원자적으로 처리한다.
	 * <ul>
	 * <li>없으면 아무 일도 하지 않는다.</li>
	 * <li>이미 사용된(회전된) 토큰이면 재사용과 같게 보고 {@link #revokeAllAndBumpGeneration}과 같은 일을 한다 — 갱신과 겹친 로그아웃이 새
	 * 리프레시·액세스 토큰을 살려 두지 않게.</li>
	 * <li>아니면 그 토큰만 지운다.</li>
	 * </ul>
	 */
	void revoke(String tokenHash);

	/**
	 * 회원의 리프레시 토큰을 모두 폐기하고 회원 토큰 세대를 올린다(지금까지 발급된 액세스 토큰 무효). 원자적으로 처리한다.
	 */
	void revokeAllAndBumpGeneration(MemberId memberId);

	/**
	 * 저장된 리프레시 토큰 상태.
	 *
	 * @param used 이미 회전에 쓰였는지
	 */
	record StoredRefreshToken(MemberId memberId, boolean used) {
	}

	sealed interface RotationResult {

		record Rotated(MemberId memberId) implements RotationResult {
		}

		record Reused(MemberId memberId) implements RotationResult {
		}

		record Unknown() implements RotationResult {
		}

	}

}
