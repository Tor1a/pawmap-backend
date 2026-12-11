package com.pawmap.member.infrastructure;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

import com.pawmap.member.application.AccessTokenDenylist;
import com.pawmap.member.application.AuthUnavailableException;
import com.pawmap.member.domain.MemberId;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Redis 액세스 토큰 무효 목록.
 * <ul>
 * <li>{@code pawmap:denied:{jti}} — 로그아웃한 토큰, 그 토큰의 남은 유효 시간만큼 TTL</li>
 * <li>{@code pawmap:token-gen:{memberId}} — 회원 토큰 세대(정수, 없으면 0). {@link RedisRefreshTokenStore}가 Lua로 올리고 TTL 14일을
 * 갱신한다. 키가 만료되어 0으로 돌아가도 그 전 세대 토큰(15분)은 이미 만료된 뒤라 안전하다.</li>
 * </ul>
 */
public class RedisAccessTokenDenylist implements AccessTokenDenylist {

	static final String JTI_KEY_PREFIX = "pawmap:denied:";

	static final String GENERATION_KEY_PREFIX = "pawmap:token-gen:";

	private final StringRedisTemplate redis;

	private final Clock clock;

	public RedisAccessTokenDenylist(StringRedisTemplate redis, Clock clock) {
		this.redis = redis;
		this.clock = clock;
	}

	@Override
	public void deny(String jti, Instant until) {
		Duration ttl = Duration.between(clock.instant(), until);
		if (ttl.isNegative() || ttl.isZero()) {
			return;
		}
		call(() -> {
			redis.opsForValue().set(JTI_KEY_PREFIX + jti, "1", ttl);
			return null;
		});
	}

	@Override
	public boolean isDenied(String jti) {
		return Boolean.TRUE.equals(call(() -> redis.hasKey(JTI_KEY_PREFIX + jti)));
	}

	@Override
	public long currentGeneration(MemberId memberId) {
		String generation = call(() -> redis.opsForValue().get(GENERATION_KEY_PREFIX + memberId.value()));
		return generation == null ? 0 : Long.parseLong(generation);
	}

	private static <T> T call(Supplier<T> operation) {
		try {
			return operation.get();
		}
		catch (DataAccessException e) {
			throw new AuthUnavailableException("액세스 토큰 무효 목록(Redis)을 쓸 수 없습니다", e);
		}
	}

}
