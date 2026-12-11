package com.pawmap.member.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MemberRepository {

	/**
	 * @throws DuplicateSocialAccountException 같은 소셜 계정의 회원이 이미 있을 때
	 */
	Member save(Member member);

	Optional<Member> findById(MemberId id);

	Optional<Member> findBySocialAccount(SocialAccount socialAccount);

	/** 주어진 ID 중 있는 회원만 돌려준다 (순서 보장 없음). */
	List<Member> findAllById(Collection<MemberId> ids);

}
