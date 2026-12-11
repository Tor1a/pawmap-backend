package com.pawmap.member.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.Nickname;
import com.pawmap.member.domain.SocialAccount;
import com.pawmap.member.domain.SocialProvider;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SocialLoginServiceIntegrationTest {

	private static final String REDIRECT = "http://localhost:5173/auth/callback";

	@Autowired
	MemberRepository memberRepository;

	@Autowired
	TokenService tokenService;

	@Autowired
	Clock clock;

	private final FakeClient kakao = new FakeClient(SocialProvider.KAKAO, true);

	private final FakeClient naver = new FakeClient(SocialProvider.NAVER, false);

	private SocialLoginService service() {
		return new SocialLoginService(List.of(kakao, naver), memberRepository, tokenService,
				Set.of(REDIRECT)::contains, clock);
	}

	@Test
	void firstLoginCreatesMemberAndIssuesTokens() {
		String id = UUID.randomUUID().toString();
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, "초코맘");

		IssuedTokens tokens = service().login(new LoginCommand("kakao", "code", REDIRECT, null));

		Member member = memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.KAKAO, id)).orElseThrow();
		assertThat(member.nickname().value()).isEqualTo("초코맘");
		assertThat(tokens.member().id()).isEqualTo(member.id().value());
		assertThat(tokens.accessToken()).isNotBlank();
		assertThat(kakao.calls.get()).isEqualTo(1);
	}

	@Test
	void missingNicknameGetsGeneratedOne() {
		String id = UUID.randomUUID().toString();
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, null);

		service().login(new LoginCommand("kakao", "code", REDIRECT, null));

		Member member = memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.KAKAO, id)).orElseThrow();
		assertThat(member.nickname().value()).startsWith("멍냥이");
	}

	@Test
	void reloginKeepsSameMemberAndNickname() {
		String id = UUID.randomUUID().toString();
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, "초코맘");
		IssuedTokens first = service().login(new LoginCommand("kakao", "code", REDIRECT, null));
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, "바뀐닉");

		IssuedTokens second = service().login(new LoginCommand("kakao", "code2", REDIRECT, null));

		assertThat(second.member().id()).isEqualTo(first.member().id());
		Member member = memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.KAKAO, id)).orElseThrow();
		assertThat(member.nickname().value()).isEqualTo("초코맘");
	}

	@Test
	void rejectsUnknownRedirectUri() {
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, UUID.randomUUID().toString(), "x");

		assertThatThrownBy(() -> service().login(new LoginCommand("kakao", "code", "http://evil/cb", null)))
			.isInstanceOf(InvalidRedirectUriException.class);
		assertThat(kakao.calls.get()).isZero();
	}

	@Test
	void unknownProviderIsRejectedBeforeCallingAnyProvider() {
		assertThatThrownBy(() -> service().login(new LoginCommand("google", "code", REDIRECT, null)))
			.isInstanceOf(UnsupportedSocialProviderException.class);
		assertThat(kakao.calls.get()).isZero();
	}

	@Test
	void suspendedMemberIsRejected() {
		String id = UUID.randomUUID().toString();
		Member member = Member.join(new SocialAccount(SocialProvider.KAKAO, id), new Nickname("정지"), Instant.now());
		member.suspend(Instant.now());
		memberRepository.save(member);
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, "정지");

		assertThatThrownBy(() -> service().login(new LoginCommand("kakao", "code", REDIRECT, null)))
			.isInstanceOf(MemberSuspendedException.class);
	}

	@Test
	void providerWithoutKeysIsUnavailable() {
		assertThatThrownBy(() -> service().login(new LoginCommand("NAVER", "code", REDIRECT, "st")))
			.isInstanceOf(SocialLoginUnavailableException.class);
		assertThat(naver.calls.get()).isZero();
	}

	@Test
	void concurrentJoinFallsBackToExistingMember() {
		String id = UUID.randomUUID().toString();
		kakao.profile = new SocialProfile(SocialProvider.KAKAO, id, "초코맘");
		// 조회 직후, 저장 직전에 다른 요청이 먼저 가입한 상황을 흉내 낸다
		MemberRepository racing = new MemberRepository() {
			private boolean first = true;

			@Override
			public Member save(Member member) {
				return memberRepository.save(member);
			}

			@Override
			public java.util.Optional<Member> findById(com.pawmap.member.domain.MemberId memberId) {
				return memberRepository.findById(memberId);
			}

			@Override
			public List<Member> findAllById(java.util.Collection<com.pawmap.member.domain.MemberId> ids) {
				return memberRepository.findAllById(ids);
			}

			@Override
			public java.util.Optional<Member> findBySocialAccount(SocialAccount account) {
				if (first) {
					first = false;
					java.util.Optional<Member> none = memberRepository.findBySocialAccount(account);
					memberRepository.save(Member.join(account, new Nickname("먼저"), Instant.now()));
					return none;
				}
				return memberRepository.findBySocialAccount(account);
			}
		};
		SocialLoginService racingService = new SocialLoginService(List.of(kakao, naver), racing, tokenService,
				Set.of(REDIRECT)::contains, clock);

		IssuedTokens tokens = racingService.login(new LoginCommand("kakao", "code", REDIRECT, null));

		Member member = memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.KAKAO, id)).orElseThrow();
		assertThat(tokens.member().id()).isEqualTo(member.id().value());
		assertThat(member.nickname().value()).isEqualTo("먼저");
	}

	static class FakeClient implements SocialOAuthClient {

		final SocialProvider provider;

		final boolean available;

		final AtomicInteger calls = new AtomicInteger();

		SocialProfile profile;

		FakeClient(SocialProvider provider, boolean available) {
			this.provider = provider;
			this.available = available;
		}

		@Override
		public SocialProvider provider() {
			return provider;
		}

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public SocialProfile fetchProfile(String code, String redirectUri, String stateOrNull) {
			calls.incrementAndGet();
			return profile;
		}

	}

}
