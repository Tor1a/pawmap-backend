package com.pawmap.member.application;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

import com.pawmap.member.domain.DuplicateSocialAccountException;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.Nickname;
import com.pawmap.member.domain.SocialAccount;
import com.pawmap.member.domain.SocialProvider;

import org.springframework.stereotype.Service;

/**
 * 소셜 로그인 유스케이스: 제공자 프로필로 회원을 찾거나 가입시키고 토큰을 발급한다.
 */
@Service
public class SocialLoginService {

	private final List<SocialOAuthClient> clients;

	private final MemberRepository memberRepository;

	private final TokenService tokenService;

	private final RedirectUriPolicy redirectUriPolicy;

	private final Clock clock;

	private final RandomGenerator random = RandomGenerator.getDefault();

	public SocialLoginService(List<SocialOAuthClient> clients, MemberRepository memberRepository,
			TokenService tokenService, RedirectUriPolicy redirectUriPolicy, Clock clock) {
		this.clients = clients;
		this.memberRepository = memberRepository;
		this.tokenService = tokenService;
		this.redirectUriPolicy = redirectUriPolicy;
		this.clock = clock;
	}

	// 일부러 @Transactional이 아니다: 제공자 HTTP 호출 동안 DB 트랜잭션을 잡지 않고, 유일 제약 위반 뒤 재조회는 새 트랜잭션이어야 한다.
	/**
	 * @throws UnsupportedSocialProviderException 모르는 제공자 이름일 때
	 * @throws InvalidRedirectUriException redirectUri가 허용 목록에 없을 때 (제공자 호출 전)
	 * @throws SocialLoginUnavailableException 제공자 앱 키가 없거나 제공자에 닿지 못할 때
	 * @throws SocialLoginFailedException 인가 코드가 거부되었을 때
	 * @throws MemberSuspendedException 정지된 회원일 때
	 */
	public IssuedTokens login(LoginCommand command) {
		SocialProvider provider = providerOf(command.provider());
		if (command.redirectUri() == null || !redirectUriPolicy.isAllowed(command.redirectUri())) {
			throw new InvalidRedirectUriException("허용되지 않은 redirectUri입니다");
		}
		SocialOAuthClient client = clients.stream()
			.filter(candidate -> candidate.provider() == provider)
			.findFirst()
			.filter(SocialOAuthClient::isAvailable)
			.orElseThrow(() -> new SocialLoginUnavailableException(
					provider + " 로그인이 설정되어 있지 않습니다"));
		SocialProfile profile = client.fetchProfile(command.code(), command.redirectUri(), command.state());
		Member member = findOrJoin(profile);
		if (!member.canLogin()) {
			throw new MemberSuspendedException("정지된 회원입니다");
		}
		return tokenService.issue(member);
	}

	private static SocialProvider providerOf(String name) {
		for (SocialProvider candidate : SocialProvider.values()) {
			if (candidate.name().equalsIgnoreCase(name)) {
				return candidate;
			}
		}
		throw new UnsupportedSocialProviderException("지원하지 않는 로그인 제공자입니다");
	}

	private Member findOrJoin(SocialProfile profile) {
		SocialAccount account = new SocialAccount(profile.provider(), profile.providerUserId());
		Optional<Member> existing = memberRepository.findBySocialAccount(account);
		if (existing.isPresent()) {
			return existing.get();
		}
		try {
			return memberRepository
				.save(Member.join(account, Nickname.fromProvider(profile.nickname(), random), clock.instant()));
		}
		catch (DuplicateSocialAccountException e) {
			// 같은 계정으로 동시에 가입한 요청이 먼저 저장됐다
			return memberRepository.findBySocialAccount(account).orElseThrow(() -> e);
		}
	}

}
