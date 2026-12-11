package com.pawmap.member.application;

import java.time.Clock;
import java.time.Instant;

import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.MemberSuspended;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 정지 유스케이스. (관리자 API는 아직 없다)
 * <p>
 * 토큰 무효화(리프레시 전부 폐기 + 토큰 세대 올림)를 커밋 <b>전</b>에 한다: 저장소 장애면 예외로 정지 자체가 롤백되어 다시 시도할 수 있다. 커밋
 * 뒤에는 {@link MemberSuspendedTokenRevoker}가 한 번 더 한다 — 커밋 전 무효화와 커밋 사이에 (아직 활동 회원으로 보여) 발급된 토큰까지 막기
 * 위해서다.
 */
@Service
public class MemberSuspensionService {

	private final MemberRepository memberRepository;

	private final TokenService tokenService;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	public MemberSuspensionService(MemberRepository memberRepository, TokenService tokenService,
			ApplicationEventPublisher events, Clock clock) {
		this.memberRepository = memberRepository;
		this.tokenService = tokenService;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * 회원을 정지한다. 이미 정지된 회원이면 아무 일도 하지 않는다.
	 * @throws MemberNotFoundException 회원이 없을 때
	 * @throws AuthUnavailableException 토큰 저장소에 닿지 못할 때 (정지는 롤백된다)
	 */
	@Transactional
	public void suspend(long memberId) {
		Member member = memberRepository.findById(new MemberId(memberId))
			.orElseThrow(() -> new MemberNotFoundException(memberId));
		Instant now = clock.instant();
		if (member.suspend(now)) {
			memberRepository.save(member);
			tokenService.revokeAll(member.id());
			events.publishEvent(new MemberSuspended(member.id(), now));
		}
	}

}
