package com.pawmap.member.infrastructure;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import com.pawmap.member.application.AuthUnavailableException;
import com.pawmap.member.application.RefreshTokenStore;
import com.pawmap.member.domain.MemberId;

import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Redis 리프레시 토큰 저장소.
 * <ul>
 * <li>{@code pawmap:refresh:{hash}} — 해시(memberId, used=0|1), 토큰 만료까지 TTL</li>
 * <li>{@code pawmap:refresh-member:{memberId}} — 회원의 토큰 해시 집합, 저장·회전 때마다 TTL 14일로 갱신</li>
 * </ul>
 * 회원 단위 폐기는 토큰 세대 키({@link RedisAccessTokenDenylist#GENERATION_KEY_PREFIX})를 같은 스크립트에서 올린다.
 * <p>
 * 사용된 토큰은 지우지 않고 used=1로 TTL 동안 남겨 재사용을 감지한다. 저장·회전 때 만료된 해시를 회원 집합에서 정리한다.
 * <p>
 * Lua 스크립트가 키를 접두사로 만들어 접근하므로 단일(standalone) Redis를 전제한다.
 */
public class RedisRefreshTokenStore implements RefreshTokenStore {

	static final String TOKEN_KEY_PREFIX = "pawmap:refresh:";

	static final String MEMBER_KEY_PREFIX = "pawmap:refresh-member:";

	private static final RedisScript<Long> SAVE_SCRIPT = script("redis/save-refresh-token.lua", Long.class);

	private static final RedisScript<String> ROTATE_SCRIPT = script("redis/rotate-refresh-token.lua", String.class);

	private static final RedisScript<String> REVOKE_SCRIPT = script("redis/revoke-refresh-token.lua", String.class);

	private static final RedisScript<Long> REVOKE_ALL_SCRIPT = script("redis/revoke-all-and-bump-generation.lua",
			Long.class);

	private final StringRedisTemplate redis;

	private final Clock clock;

	public RedisRefreshTokenStore(StringRedisTemplate redis, Clock clock) {
		this.redis = redis;
		this.clock = clock;
	}

	@Override
	public void save(String tokenHash, MemberId memberId, Instant expiresAt) {
		long ttlSeconds = Duration.between(clock.instant(), expiresAt).toSeconds();
		if (ttlSeconds <= 0) {
			throw new IllegalArgumentException("이미 만료된 리프레시 토큰은 저장할 수 없습니다");
		}
		call(() -> redis.execute(SAVE_SCRIPT, List.of(tokenKey(tokenHash), memberKey(memberId)), tokenHash,
				String.valueOf(memberId.value()), String.valueOf(ttlSeconds), TOKEN_KEY_PREFIX));
	}

	@Override
	public RotationResult rotate(String oldHash, String newHash, Instant now) {
		String result = call(() -> redis.execute(ROTATE_SCRIPT, List.of(tokenKey(oldHash), tokenKey(newHash)), newHash,
				String.valueOf(REFRESH_TOKEN_TTL.toSeconds()), MEMBER_KEY_PREFIX, TOKEN_KEY_PREFIX));
		if (result == null || result.equals("unknown")) {
			return new RotationResult.Unknown();
		}
		int separator = result.indexOf(':');
		String outcome = result.substring(0, separator);
		MemberId memberId = new MemberId(Long.parseLong(result.substring(separator + 1)));
		return switch (outcome) {
			case "rotated" -> new RotationResult.Rotated(memberId);
			case "reused" -> new RotationResult.Reused(memberId);
			default -> throw new IllegalStateException("알 수 없는 회전 결과: " + outcome);
		};
	}

	@Override
	public Optional<StoredRefreshToken> find(String tokenHash) {
		List<Object> fields = call(() -> redis.opsForHash().multiGet(tokenKey(tokenHash), List.of("memberId", "used")));
		if (fields == null || fields.get(0) == null) {
			return Optional.empty();
		}
		return Optional.of(new StoredRefreshToken(new MemberId(Long.parseLong((String) fields.get(0))),
				"1".equals(fields.get(1))));
	}

	@Override
	public void revoke(String tokenHash) {
		call(() -> redis.execute(REVOKE_SCRIPT, List.of(tokenKey(tokenHash)), tokenHash, MEMBER_KEY_PREFIX,
				TOKEN_KEY_PREFIX, RedisAccessTokenDenylist.GENERATION_KEY_PREFIX, generationTtlSeconds()));
	}

	@Override
	public void revokeAllAndBumpGeneration(MemberId memberId) {
		call(() -> redis.execute(REVOKE_ALL_SCRIPT,
				List.of(memberKey(memberId), RedisAccessTokenDenylist.GENERATION_KEY_PREFIX + memberId.value()),
				TOKEN_KEY_PREFIX, generationTtlSeconds()));
	}

	/** 세대 키 TTL: 리프레시 토큰 유효 시간(14일). 액세스 토큰(15분)보다 충분히 길면 된다. */
	private static String generationTtlSeconds() {
		return String.valueOf(REFRESH_TOKEN_TTL.toSeconds());
	}

	private static String tokenKey(String tokenHash) {
		return TOKEN_KEY_PREFIX + tokenHash;
	}

	private static String memberKey(MemberId memberId) {
		return MEMBER_KEY_PREFIX + memberId.value();
	}

	private static <T> RedisScript<T> script(String path, Class<T> resultType) {
		DefaultRedisScript<T> script = new DefaultRedisScript<>();
		script.setLocation(new ClassPathResource(path));
		script.setResultType(resultType);
		return script;
	}

	private static <T> T call(Supplier<T> operation) {
		try {
			return operation.get();
		}
		catch (DataAccessException e) {
			throw new AuthUnavailableException("리프레시 토큰 저장소(Redis)를 쓸 수 없습니다", e);
		}
	}

}
