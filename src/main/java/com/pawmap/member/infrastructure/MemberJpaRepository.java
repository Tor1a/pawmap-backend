package com.pawmap.member.infrastructure;

import java.util.Optional;

import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.SocialAccount;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MemberJpaRepository extends JpaRepository<Member, Long> {

	@Query("SELECT m FROM Member m WHERE m.socialAccount = :account")
	Optional<Member> findBySocialAccount(@Param("account") SocialAccount account);

}
