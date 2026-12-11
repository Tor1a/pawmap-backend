package com.pawmap.member.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import com.pawmap.member.application.AccessTokenReader.AccessTokenClaims;
import com.pawmap.member.application.RefreshTokenStore.RotationResult;
import com.pawmap.member.application.RefreshTokenStore.StoredRefreshToken;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;

import org.springframework.stereotype.Service;

/**
 * 토큰 발급·갱신·로그아웃 유스케이스.
 * <p>
 * 리프레시 토큰은 무작위 256비트 값(Base64URL, 패딩 없음)이고 저장소에는 SHA-256 해시만 둔다. 갱신할 때마다 새 토큰으로 바꾸며,
 * 이미 쓴 토큰이 다시 오면 탈취로 보고 그 회원의 리프레시 토큰을 모두 폐기한다.
 */
@Service
public class TokenService {

	private static final int REFRESH_TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	private final MemberRepository memberRepository;

	private final TokenIssuer tokenIssuer;

	private final RefreshTokenStore refreshTokenStore;

	private final AccessTokenDenylist accessTokenDenylist;

	private final AccessTokenReader accessTokenReader;

	private final Clock clock;

	public TokenService(MemberRepository memberRepository, TokenIssuer tokenIssuer,
			RefreshTokenStore refreshTokenStore, AccessTokenDenylist accessTokenDenylist,
			AccessTokenReader accessTokenReader, Clock clock) {
		this.accessTokenReader = accessTokenReader;
		this.memberRepository = memberRepository;
		this.tokenIssuer = tokenIssuer;
		this.refreshTokenStore = refreshTokenStore;
		this.accessTokenDenylist = accessTokenDenylist;
		this.clock = clock;
	}

	/**
	 * 회원에게 새 토큰 쌍을 발급한다 (로그인).
	 * <p>
	 * 순서: 토큰 세대 읽기 → 회원 상태 다시 확인(DB) → 서명. 확인 뒤에 정지가 세대를 올리면 이 토큰은 낮은 세대라 거부된다.
	 * @throws MemberSuspendedException 회원이 활동 중이 아닐 때
	 * @throws AuthUnavailableException 저장소에 닿지 못할 때
	 */
	public IssuedTokens issue(Member member) {
		long generation = accessTokenDenylist.currentGeneration(member.id());
		Member current = memberRepository.findById(member.id())
			.filter(Member::canLogin)
			.orElseThrow(() -> new MemberSuspendedException("정지된 회원입니다"));
		Instant now = clock.instant();
		String refreshToken = newRefreshToken();
		IssuedTokens issued = tokens(current, generation, refreshToken, now);
		refreshTokenStore.save(hashOf(refreshToken), current.id(), now.plus(RefreshTokenStore.REFRESH_TOKEN_TTL));
		return issued;
	}

	/**
	 * 리프레시 토큰을 새 토큰 쌍으로 바꾼다.
	 * <p>
	 * 순서: 토큰 상태를 바꾸지 않고 읽기 → 회원 확인(DB) → 새 액세스·리프레시 토큰 생성(서명) → 회전. 회전 전 단계가 실패해도 옛 토큰은 그대로
	 * 남아 다시 시도할 수 있고, 회전이 {@code Rotated}일 때만 미리 만든 토큰을 돌려준다(회전 뒤에 실패할 일을 남기지 않는다).
	 * @throws InvalidRefreshTokenException 토큰이 없거나 이미 쓰였거나(이때 회원 토큰 전부 폐기) 회원이 활동 중이 아닐 때
	 * @throws AuthUnavailableException 저장소에 닿지 못할 때
	 */
	public IssuedTokens refresh(String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank()) {
			throw new InvalidRefreshTokenException("리프레시 토큰이 없습니다");
		}
		String oldHash = hashOf(refreshToken);
		StoredRefreshToken stored = refreshTokenStore.find(oldHash)
			.orElseThrow(() -> new InvalidRefreshTokenException("유효하지 않은 리프레시 토큰입니다"));
		if (stored.used()) {
			throw reused(stored.memberId());
		}
		// 세대를 회원 확인보다 먼저 읽는다: 확인 뒤 정지가 세대를 올리면 이 토큰은 거부된다
		long generation = accessTokenDenylist.currentGeneration(stored.memberId());
		Member member = memberRepository.findById(stored.memberId()).filter(Member::isActive).orElse(null);
		if (member == null) {
			refreshTokenStore.revokeAllAndBumpGeneration(stored.memberId());
			throw new InvalidRefreshTokenException("활동 중인 회원이 아닙니다");
		}
		// 서명 등 실패할 수 있는 일은 모두 회전 전에 끝낸다: 회전 뒤에 실패하면 옛 토큰은 "사용됨"인데 새 토큰은 못 받아 로그아웃된다
		Instant now = clock.instant();
		String newRefreshToken = newRefreshToken();
		IssuedTokens issued = tokens(member, generation, newRefreshToken, now);
		RotationResult result = refreshTokenStore.rotate(oldHash, hashOf(newRefreshToken), now);
		return switch (result) {
			// 읽은 뒤 회전 전에 로그아웃 등으로 폐기됐다
			case RotationResult.Unknown() -> throw new InvalidRefreshTokenException("유효하지 않은 리프레시 토큰입니다");
			// 읽은 뒤 회전 전에 같은 토큰으로 다른 갱신이 먼저 끝났다
			case RotationResult.Reused(MemberId memberId) -> throw reused(memberId);
			case RotationResult.Rotated(MemberId memberId) -> {
				if (!memberId.equals(member.id())) {
					throw new IllegalStateException("회전한 토큰의 회원이 읽은 회원과 다릅니다");
				}
				yield issued;
			}
		};
	}

	/**
	 * 로그아웃: 액세스 토큰 원문이 유효하면(서명·만료) 남은 유효 시간 동안 무효로 두고, 리프레시 토큰이 있으면 폐기한다.
	 * @param accessTokenOrNull Bearer 액세스 토큰 원문. 없거나 무효(위조·만료)면 무효 목록에 넣지 않는다
	 * @throws AuthUnavailableException 저장소에 닿지 못할 때
	 */
	public void logout(String accessTokenOrNull, String refreshTokenOrNull) {
		AccessTokenClaims claims = accessTokenOrNull == null || accessTokenOrNull.isBlank() ? null
				: accessTokenReader.read(accessTokenOrNull).orElse(null);
		logout(claims == null ? null : claims.jti(), claims == null ? null : claims.expiresAt(), refreshTokenOrNull);
	}

	/**
	 * 로그아웃: 액세스 토큰이 있으면 남은 유효 시간 동안 무효로 두고, 리프레시 토큰이 있으면 폐기한다. 이미 회전된 리프레시 토큰이면(갱신과 겹친
	 * 로그아웃) 회원 리프레시 토큰을 모두 폐기하고({@link RefreshTokenStore#revoke}) 지금까지 발급된 그 회원의 액세스 토큰도 회원 단위로 무효로
	 * 둔다.
	 * @param jtiOrNull 유효한 액세스 토큰이 없으면(없음·만료·위조) null
	 * @param accessExpiresAtOrNull {@code jtiOrNull} 토큰의 만료 시각
	 * @throws AuthUnavailableException 저장소에 닿지 못할 때
	 */
	public void logout(String jtiOrNull, Instant accessExpiresAtOrNull, String refreshTokenOrNull) {
		if (jtiOrNull != null && !jtiOrNull.isBlank() && accessExpiresAtOrNull != null) {
			accessTokenDenylist.deny(jtiOrNull, accessExpiresAtOrNull);
		}
		if (refreshTokenOrNull != null && !refreshTokenOrNull.isBlank()) {
			// 이미 회전된 토큰이면 저장소가 회원 토큰을 모두 폐기하고 세대를 올린다(겹친 갱신이 발급한 액세스 토큰도 무효)
			refreshTokenStore.revoke(hashOf(refreshTokenOrNull));
		}
	}

	/**
	 * 회원의 리프레시 토큰을 모두 폐기하고 토큰 세대를 올려 지금까지 발급된 액세스 토큰도 무효로 둔다 (정지 등).
	 * @throws AuthUnavailableException 저장소에 닿지 못할 때
	 */
	public void revokeAll(MemberId memberId) {
		refreshTokenStore.revokeAllAndBumpGeneration(memberId);
	}

	/**
	 * 재사용 감지(탈취 의심): 회원 리프레시 토큰을 모두 폐기하고 세대를 올려 지금까지 발급된 액세스 토큰도 무효로 둔다.
	 */
	private InvalidRefreshTokenException reused(MemberId memberId) {
		refreshTokenStore.revokeAllAndBumpGeneration(memberId);
		return new InvalidRefreshTokenException("이미 사용된 리프레시 토큰입니다");
	}

	private IssuedTokens tokens(Member member, long generation, String refreshToken, Instant now) {
		String accessToken = tokenIssuer.issueAccessToken(member.id(), member.role(), generation, now);
		return new IssuedTokens(accessToken, TokenIssuer.ACCESS_TOKEN_TTL.toSeconds(), refreshToken,
				new MemberSummaryResult(member.id().value(), member.nickname().value(), member.role().name()));
	}

	private String newRefreshToken() {
		byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/**
	 * 저장소 키로 쓰는 리프레시 토큰 해시(SHA-256, 소문자 hex).
	 */
	static String hashOf(String refreshToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(refreshToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
		}
	}

}
