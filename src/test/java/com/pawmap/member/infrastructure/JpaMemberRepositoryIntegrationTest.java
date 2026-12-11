package com.pawmap.member.infrastructure;

import java.time.Instant;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.domain.DuplicateSocialAccountException;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.Nickname;
import com.pawmap.member.domain.SocialAccount;
import com.pawmap.member.domain.SocialProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class JpaMemberRepositoryIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

	@Autowired
	MemberRepository memberRepository;

	@Autowired
	EntityManager entityManager;

	private Member member(SocialProvider provider, String id) {
		return Member.join(new SocialAccount(provider, id), new Nickname("초코맘"), NOW);
	}

	@Test
	void savesAndFindsBySocialAccount() {
		Member saved = memberRepository.save(member(SocialProvider.KAKAO, "123"));
		entityManager.flush();
		entityManager.clear();

		Member found = memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.KAKAO, "123")).orElseThrow();

		assertThat(found.id()).isEqualTo(saved.id());
		assertThat(found.nickname().value()).isEqualTo("초코맘");
		assertThat(found.joinedAt()).isEqualTo(NOW);
		assertThat(memberRepository.findById(saved.id())).isPresent();
	}

	@Test
	void findAllByIdReturnsOnlyExisting() {
		Member a = memberRepository.save(member(SocialProvider.KAKAO, "a"));
		Member b = memberRepository.save(member(SocialProvider.NAVER, "b"));
		entityManager.flush();
		entityManager.clear();

		assertThat(memberRepository.findAllById(java.util.List.of(a.id(), b.id(), new MemberId(Long.MAX_VALUE))))
			.extracting(Member::id)
			.containsExactlyInAnyOrder(a.id(), b.id());
		assertThat(memberRepository.findAllById(java.util.List.of())).isEmpty();
	}

	@Test
	void duplicateSocialAccountIsRejected() {
		memberRepository.save(member(SocialProvider.KAKAO, "123"));
		entityManager.flush();

		assertThatThrownBy(() -> {
			memberRepository.save(member(SocialProvider.KAKAO, "123"));
			entityManager.flush();
		}).isInstanceOf(DuplicateSocialAccountException.class);
	}

	@Test
	void sameIdOnDifferentProvidersAreDistinct() {
		Member kakao = memberRepository.save(member(SocialProvider.KAKAO, "123"));
		Member naver = memberRepository.save(member(SocialProvider.NAVER, "123"));
		entityManager.flush();

		assertThat(kakao.id()).isNotEqualTo(naver.id());
		assertThat(memberRepository.findBySocialAccount(new SocialAccount(SocialProvider.NAVER, "123")))
			.hasValueSatisfying(m -> assertThat(m.id()).isEqualTo(naver.id()));
	}

}
