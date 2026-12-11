package com.pawmap.member.application;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 조회 전용 유스케이스. 다른 컨텍스트(리뷰 작성자 닉네임 등)도 이 서비스로 회원 정보를 읽는다.
 */
@Service
@Transactional(readOnly = true)
public class MemberQueryService {

	private final MemberRepository memberRepository;

	public MemberQueryService(MemberRepository memberRepository) {
		this.memberRepository = memberRepository;
	}

	/**
	 * @throws MemberNotFoundException 회원이 없을 때
	 */
	public MemberSummaryResult me(long memberId) {
		Member member = memberRepository.findById(new MemberId(memberId))
			.orElseThrow(() -> new MemberNotFoundException(memberId));
		return new MemberSummaryResult(member.id().value(), member.nickname().value(), member.role().name());
	}

	/**
	 * 회원 ID → 닉네임. 없는 회원은 결과에서 빠진다.
	 */
	public Map<Long, String> nicknames(Set<Long> memberIds) {
		if (memberIds.isEmpty()) {
			return Map.of();
		}
		return memberRepository.findAllById(memberIds.stream().map(MemberId::new).toList())
			.stream()
			.collect(Collectors.toUnmodifiableMap(member -> member.id().value(), member -> member.nickname().value()));
	}

}
