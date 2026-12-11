package com.pawmap.member.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.pawmap.member.domain.DuplicateSocialAccountException;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.SocialAccount;

import org.hibernate.exception.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
class JpaMemberRepository implements MemberRepository {

	/** V5__create_member.sql 의 (provider, provider_user_id) 유일 제약. */
	static final String SOCIAL_ACCOUNT_CONSTRAINT = "uq_member_social_account";

	private final MemberJpaRepository jpaRepository;

	JpaMemberRepository(MemberJpaRepository jpaRepository) {
		this.jpaRepository = jpaRepository;
	}

	@Override
	public Member save(Member member) {
		try {
			return jpaRepository.save(member);
		}
		catch (DataIntegrityViolationException e) {
			if (isSocialAccountViolation(e)) {
				throw new DuplicateSocialAccountException(member.socialAccount().provider());
			}
			throw e;
		}
	}

	private static boolean isSocialAccountViolation(DataIntegrityViolationException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation
					&& SOCIAL_ACCOUNT_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName())) {
				return true;
			}
		}
		String message = e.getMostSpecificCause().getMessage();
		return message != null && message.contains(SOCIAL_ACCOUNT_CONSTRAINT);
	}

	@Override
	public Optional<Member> findById(MemberId id) {
		return jpaRepository.findById(id.value());
	}

	@Override
	public Optional<Member> findBySocialAccount(SocialAccount socialAccount) {
		return jpaRepository.findBySocialAccount(socialAccount);
	}

	@Override
	public List<Member> findAllById(Collection<MemberId> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		return jpaRepository.findAllById(ids.stream().map(MemberId::value).toList());
	}

}
