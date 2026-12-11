package com.pawmap.member.application;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.Nickname;
import com.pawmap.member.domain.SocialAccount;
import com.pawmap.member.domain.SocialProvider;
import com.pawmap.member.infrastructure.RedisAccessTokenDenylist;
import com.pawmap.member.infrastructure.RedisRefreshTokenStore;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TokenServiceIntegrationTest {

	@Autowired
	TokenService tokenService;

	@Autowired
	MemberRepository memberRepository;

	@Autowired
	AccessTokenDenylist accessTokenDenylist;

	@Autowired
	TokenIssuer tokenIssuer;

	@Autowired
	AccessTokenReader accessTokenReader;

	@Autowired
	RefreshTokenStore refreshTokenStore;

	@Autowired
	JwtDecoder jwtDecoder;

	@Autowired
	StringRedisTemplate redis;

	@Autowired
	Clock clock;

	private Member newMember() {
		return memberRepository.save(Member.join(new SocialAccount(SocialProvider.KAKAO, UUID.randomUUID().toString()),
				new Nickname("초코맘"), Instant.now()));
	}

	private void assertRejected(String accessToken) {
		assertThatThrownBy(() -> jwtDecoder.decode(accessToken)).isInstanceOf(JwtException.class);
	}

	@Test
	void issueReturnsAccessAndRefreshTokens() {
		Member member = newMember();

		IssuedTokens tokens = tokenService.issue(member);

		assertThat(tokens.accessToken()).isNotBlank();
		assertThat(tokens.expiresInSeconds()).isEqualTo(900);
		// 32바이트 Base64URL(패딩 없음) = 43자
		assertThat(tokens.refreshToken()).hasSize(43).matches("[A-Za-z0-9_-]+");
		assertThat(tokens.member()).isEqualTo(new MemberSummaryResult(member.id().value(), "초코맘", "USER"));
	}

	@Test
	void refreshTokenIsStoredOnlyAsHash() {
		Member member = newMember();

		IssuedTokens tokens = tokenService.issue(member);

		assertThat(redis.hasKey("pawmap:refresh:" + tokens.refreshToken())).isFalse();
		String hash = TokenService.hashOf(tokens.refreshToken());
		assertThat(redis.opsForHash().get("pawmap:refresh:" + hash, "memberId"))
			.isEqualTo(String.valueOf(member.id().value()));
		assertThat(redis.getExpire("pawmap:refresh:" + hash)).isBetween(Duration.ofDays(14).minusMinutes(1).toSeconds(),
				Duration.ofDays(14).toSeconds());
		assertThat(redis.opsForSet().isMember("pawmap:refresh-member:" + member.id().value(), hash)).isTrue();
	}

	@Test
	void refreshRotates() {
		Member member = newMember();
		IssuedTokens first = tokenService.issue(member);

		IssuedTokens second = tokenService.refresh(first.refreshToken());

		assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
		assertThat(second.accessToken()).isNotBlank();
		assertThat(second.member().id()).isEqualTo(member.id().value());

		IssuedTokens third = tokenService.refresh(second.refreshToken());
		assertThat(third.refreshToken()).isNotEqualTo(second.refreshToken());
	}

	@Test
	void reuseRevokesFamily() {
		Member member = newMember();
		IssuedTokens first = tokenService.issue(member);
		IssuedTokens second = tokenService.refresh(first.refreshToken());

		assertThatThrownBy(() -> tokenService.refresh(first.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThatThrownBy(() -> tokenService.refresh(second.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		// 감지 전에 발급된 액세스 토큰도 세대가 올라 무효
		assertRejected(first.accessToken());
		assertRejected(second.accessToken());
	}

	@Test
	void concurrentReuseRevokesFamily() throws Exception {
		Member member = newMember();
		String r1 = tokenService.issue(member).refreshToken();
		CountDownLatch start = new CountDownLatch(1);
		Callable<IssuedTokens> refresh = () -> {
			start.await();
			return tokenService.refresh(r1);
		};

		List<IssuedTokens> succeeded = new ArrayList<>();
		List<Throwable> failed = new ArrayList<>();
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<IssuedTokens> a = executor.submit(refresh);
			Future<IssuedTokens> b = executor.submit(refresh);
			start.countDown();
			for (Future<IssuedTokens> future : List.of(a, b)) {
				try {
					succeeded.add(future.get());
				}
				catch (java.util.concurrent.ExecutionException e) {
					failed.add(e.getCause());
				}
			}
		}

		assertThat(succeeded).hasSize(1);
		assertThat(failed).singleElement().isInstanceOf(InvalidRefreshTokenException.class);
		// 재사용 감지로 회원의 리프레시 토큰이 전부 폐기되어, 먼저 받은 새 토큰도 쓸 수 없다
		assertThatThrownBy(() -> tokenService.refresh(succeeded.getFirst().refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThatThrownBy(() -> tokenService.refresh(r1)).isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	void unknownTokenRejected() {
		assertThatThrownBy(() -> tokenService.refresh("not-a-token")).isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	void suspendedMemberRefreshRejected() {
		Member member = newMember();
		IssuedTokens first = tokenService.issue(member);
		IssuedTokens other = tokenService.issue(member);
		member.suspend(Instant.now());
		memberRepository.save(member);

		assertThatThrownBy(() -> tokenService.refresh(first.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		// 정지 회원의 리프레시 토큰은 모두 폐기된다
		assertThat(redis.hasKey("pawmap:refresh-member:" + member.id().value())).isFalse();
		assertThat(redis.hasKey("pawmap:refresh:" + TokenService.hashOf(other.refreshToken()))).isFalse();
		assertThatThrownBy(() -> tokenService.refresh(other.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	void logoutRevokesRefreshAndDeniesJti() {
		Member member = newMember();
		IssuedTokens tokens = tokenService.issue(member);
		String jti = UUID.randomUUID().toString();
		Instant accessExpiresAt = clock.instant().plus(Duration.ofMinutes(10));

		tokenService.logout(jti, accessExpiresAt, tokens.refreshToken());

		assertThatThrownBy(() -> tokenService.refresh(tokens.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThat(accessTokenDenylist.isDenied(jti)).isTrue();
		assertThat(accessTokenDenylist.isDenied(UUID.randomUUID().toString())).isFalse();
		assertThat(redis.getExpire("pawmap:denied:" + jti)).isPositive()
			.isLessThanOrEqualTo(Duration.ofMinutes(10).toSeconds());
		assertThat(redis.opsForSet().isMember("pawmap:refresh-member:" + member.id().value(),
				TokenService.hashOf(tokens.refreshToken()))).isFalse();
	}

	@Test
	void logoutWithoutRefreshTokenOnlyDeniesJti() {
		String jti = UUID.randomUUID().toString();

		tokenService.logout(jti, clock.instant().plus(Duration.ofMinutes(5)), null);

		assertThat(accessTokenDenylist.isDenied(jti)).isTrue();
	}

	@Test
	void logoutWithoutAccessTokenOnlyRevokesRefresh() {
		IssuedTokens tokens = tokenService.issue(newMember());

		tokenService.logout(null, null, tokens.refreshToken());

		assertThatThrownBy(() -> tokenService.refresh(tokens.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThat(redis.hasKey("pawmap:denied:null")).isFalse();
	}

	@Test
	void logoutWithRotatedRefreshTokenRevokesTheNewOneToo() {
		Member member = newMember();
		IssuedTokens r1 = tokenService.issue(member);
		IssuedTokens other = tokenService.issue(member);
		IssuedTokens r2 = tokenService.refresh(r1.refreshToken());

		// 갱신과 겹친 로그아웃: 옛(이미 회전된) 토큰으로 로그아웃하면 회전으로 생긴 새 토큰도 죽는다
		tokenService.logout(null, null, r1.refreshToken());

		// 겹친 갱신이 발급한 액세스 토큰도 세대가 올라 무효 (서명·만료는 여전히 유효)
		assertRejected(r2.accessToken());
		assertThat(accessTokenReader.read(r2.accessToken())).isPresent();

		assertThatThrownBy(() -> tokenService.refresh(r2.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThatThrownBy(() -> tokenService.refresh(other.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	void logoutWithUnusedRefreshTokenRevokesOnlyThatToken() {
		Member member = newMember();
		IssuedTokens a = tokenService.issue(member);
		IssuedTokens b = tokenService.issue(member);

		tokenService.logout(null, null, a.refreshToken());
		tokenService.logout(null, null, "unknown-token");

		assertThatThrownBy(() -> tokenService.refresh(a.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThat(redis.opsForSet().isMember("pawmap:refresh-member:" + member.id().value(),
				TokenService.hashOf(a.refreshToken()))).isFalse();
		assertThat(tokenService.refresh(b.refreshToken()).refreshToken()).isNotBlank();
	}

	@Test
	void logoutWithAccessTokenTextDeniesItsJti() {
		IssuedTokens tokens = tokenService.issue(newMember());
		String jti = accessTokenReader.read(tokens.accessToken()).orElseThrow().jti();

		tokenService.logout(tokens.accessToken(), null);
		tokenService.logout("forged.token.value", null);

		assertThat(accessTokenDenylist.isDenied(jti)).isTrue();
	}

	@Test
	void memberLookupFailureLeavesRefreshTokenUnusedForRetry() {
		Member member = newMember();
		IssuedTokens r1 = tokenService.issue(member);
		IssuedTokens otherSession = tokenService.issue(member);
		MemberRepository failingOnce = new MemberRepository() {
			private boolean failed;

			@Override
			public Member save(Member m) {
				return memberRepository.save(m);
			}

			@Override
			public java.util.Optional<Member> findById(MemberId id) {
				if (!failed) {
					failed = true;
					throw new org.springframework.dao.DataAccessResourceFailureException("DB down");
				}
				return memberRepository.findById(id);
			}

			@Override
			public java.util.Optional<Member> findBySocialAccount(SocialAccount account) {
				return memberRepository.findBySocialAccount(account);
			}

			@Override
			public List<Member> findAllById(java.util.Collection<MemberId> ids) {
				return memberRepository.findAllById(ids);
			}
		};
		TokenService service = new TokenService(failingOnce, tokenIssuer, refreshTokenStore, accessTokenDenylist,
				accessTokenReader, clock);

		assertThatThrownBy(() -> service.refresh(r1.refreshToken()))
			.isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);
		assertThat(refreshTokenStore.find(TokenService.hashOf(r1.refreshToken())).orElseThrow().used()).isFalse();

		IssuedTokens retried = service.refresh(r1.refreshToken());
		assertThat(retried.member()).isEqualTo(new MemberSummaryResult(member.id().value(), "초코맘", "USER"));
		assertThat(tokenService.refresh(otherSession.refreshToken()).refreshToken()).isNotBlank();
		assertThat(tokenService.refresh(retried.refreshToken()).refreshToken()).isNotBlank();
	}

	@Test
	void signingFailureBeforeRotationLeavesRefreshTokenUsable() {
		Member member = newMember();
		IssuedTokens r1 = tokenService.issue(member);
		java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean();
		TokenIssuer failingOnce = (memberId, role, generation, now) -> {
			if (failed.compareAndSet(false, true)) {
				throw new IllegalStateException("signing failed");
			}
			return tokenIssuer.issueAccessToken(memberId, role, generation, now);
		};
		TokenService service = new TokenService(memberRepository, failingOnce, refreshTokenStore, accessTokenDenylist,
				accessTokenReader, clock);

		assertThatThrownBy(() -> service.refresh(r1.refreshToken())).isInstanceOf(IllegalStateException.class);
		assertThat(refreshTokenStore.find(TokenService.hashOf(r1.refreshToken())).orElseThrow().used()).isFalse();

		IssuedTokens retried = service.refresh(r1.refreshToken());
		assertThat(retried.accessToken()).isNotBlank();
		assertThat(tokenService.refresh(retried.refreshToken()).refreshToken()).isNotBlank();
	}

	@Test
	void expiredAccessTokenIsNotStoredInDenylist() {
		String jti = UUID.randomUUID().toString();

		tokenService.logout(jti, clock.instant().minusSeconds(1), null);

		assertThat(redis.hasKey("pawmap:denied:" + jti)).isFalse();
	}

	@Test
	void bumpingGenerationRejectsOlderAccessTokensButNotSameSecondReissue() {
		Member member = newMember();
		IssuedTokens before = tokenService.issue(member);
		assertThat(jwtDecoder.decode(before.accessToken()).getSubject()).isEqualTo(String.valueOf(member.id().value()));
		long generation = accessTokenDenylist.currentGeneration(member.id());

		tokenService.revokeAll(member.id());

		assertThat(accessTokenDenylist.currentGeneration(member.id())).isEqualTo(generation + 1);
		assertThat(redis.getExpire("pawmap:token-gen:" + member.id().value())).isPositive()
			.isLessThanOrEqualTo(Duration.ofDays(14).toSeconds());
		assertRejected(before.accessToken());
		assertThatThrownBy(() -> tokenService.refresh(before.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		// 같은 초에 다시 로그인해도 새 토큰은 새 세대를 담아 통과한다
		IssuedTokens after = tokenService.issue(member);
		assertThat(jwtDecoder.decode(after.accessToken()).getClaim("gen").toString())
			.isEqualTo(String.valueOf(generation + 1));
	}

	@Test
	void suspensionBetweenMemberCheckAndSigningMakesIssuedTokenStale() {
		Member member = newMember();
		MemberRepository suspendsDuringLookup = new MemberRepository() {
			@Override
			public Member save(Member m) {
				return memberRepository.save(m);
			}

			@Override
			public java.util.Optional<Member> findById(MemberId id) {
				java.util.Optional<Member> found = memberRepository.findById(id);
				// 회원 확인은 활동 회원으로 끝났지만, 서명 전에 정지가 세대를 올린다
				tokenService.revokeAll(id);
				return found;
			}

			@Override
			public java.util.Optional<Member> findBySocialAccount(SocialAccount account) {
				return memberRepository.findBySocialAccount(account);
			}

			@Override
			public List<Member> findAllById(java.util.Collection<MemberId> ids) {
				return memberRepository.findAllById(ids);
			}
		};
		TokenService service = new TokenService(suspendsDuringLookup, tokenIssuer, refreshTokenStore,
				accessTokenDenylist, accessTokenReader, clock);

		IssuedTokens issued = service.issue(member);

		assertRejected(issued.accessToken());
	}

	@Test
	void revokeAllRevokesEveryRefreshToken() {
		Member member = newMember();
		IssuedTokens a = tokenService.issue(member);
		IssuedTokens b = tokenService.issue(member);

		tokenService.revokeAll(member.id());

		assertThatThrownBy(() -> tokenService.refresh(a.refreshToken())).isInstanceOf(InvalidRefreshTokenException.class);
		assertThatThrownBy(() -> tokenService.refresh(b.refreshToken())).isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	void expiredHashesArePrunedFromMemberSetOnSaveAndRotate() {
		Member member = newMember();
		String memberKey = "pawmap:refresh-member:" + member.id().value();
		IssuedTokens expiredOnSave = tokenService.issue(member);
		IssuedTokens expiredOnRotate = tokenService.issue(member);
		IssuedTokens live = tokenService.issue(member);
		String expiredOnSaveHash = TokenService.hashOf(expiredOnSave.refreshToken());
		String expiredOnRotateHash = TokenService.hashOf(expiredOnRotate.refreshToken());

		// 만료를 흉내 낸다: 토큰 키만 사라지고 회원 집합에는 해시가 남는다
		redis.delete("pawmap:refresh:" + expiredOnSaveHash);
		tokenService.issue(member);
		assertThat(redis.opsForSet().isMember(memberKey, expiredOnSaveHash)).isFalse();

		redis.delete("pawmap:refresh:" + expiredOnRotateHash);
		IssuedTokens rotated = tokenService.refresh(live.refreshToken());
		assertThat(redis.opsForSet().isMember(memberKey, expiredOnRotateHash)).isFalse();
		// 사용됐지만 아직 만료되지 않은 해시는 재사용 감지를 위해 남는다
		assertThat(redis.opsForSet().isMember(memberKey, TokenService.hashOf(live.refreshToken()))).isTrue();
		assertThat(redis.opsForSet().isMember(memberKey, TokenService.hashOf(rotated.refreshToken()))).isTrue();
	}

	@Test
	void redisDownThrowsAuthUnavailable() throws IOException {
		LettuceConnectionFactory factory = new LettuceConnectionFactory(
				new RedisStandaloneConfiguration("localhost", unusedPort()),
				LettuceClientConfiguration.builder().commandTimeout(Duration.ofMillis(500)).build());
		factory.afterPropertiesSet();
		factory.start();
		try {
			StringRedisTemplate downRedis = new StringRedisTemplate(factory);
			RedisRefreshTokenStore store = new RedisRefreshTokenStore(downRedis, clock);
			RedisAccessTokenDenylist denylist = new RedisAccessTokenDenylist(downRedis, clock);
			TokenService service = new TokenService(memberRepository, tokenIssuer, store, denylist, accessTokenReader, clock);
			Member member = newMember();

			assertThatThrownBy(() -> service.issue(member)).isInstanceOf(AuthUnavailableException.class);
			assertThatThrownBy(() -> service.refresh("any-token")).isInstanceOf(AuthUnavailableException.class);
			assertThatThrownBy(() -> service.logout("jti", clock.instant().plusSeconds(60), "any-token"))
				.isInstanceOf(AuthUnavailableException.class);
			assertThatThrownBy(() -> denylist.isDenied("jti")).isInstanceOf(AuthUnavailableException.class);
			assertThatThrownBy(() -> denylist.currentGeneration(member.id()))
				.isInstanceOf(AuthUnavailableException.class);
		}
		finally {
			factory.destroy();
		}
	}

	private static int unusedPort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

}
