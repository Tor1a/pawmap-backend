package com.pawmap.member.domain;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberTest {

	private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

	private Member newMember() {
		return Member.join(new SocialAccount(SocialProvider.KAKAO, "123"), new Nickname("초코맘"), NOW);
	}

	@Test
	void joinCreatesActiveUser() {
		Member member = newMember();

		assertThat(member.role()).isEqualTo(MemberRole.USER);
		assertThat(member.status()).isEqualTo(MemberStatus.ACTIVE);
		assertThat(member.isActive()).isTrue();
		assertThat(member.joinedAt()).isEqualTo(NOW);
	}

	@Test
	void suspendMakesInactiveAndIsIdempotent() {
		Member member = newMember();

		assertThat(member.suspend(NOW)).isTrue();
		assertThat(member.suspend(NOW.plusSeconds(60))).isFalse();

		assertThat(member.status()).isEqualTo(MemberStatus.SUSPENDED);
		assertThat(member.isActive()).isFalse();
	}

	@Test
	void suspendedMemberCannotLogin() {
		Member member = newMember();
		assertThat(member.canLogin()).isTrue();

		member.suspend(NOW);

		assertThat(member.canLogin()).isFalse();
	}

	@Test
	void socialAccountValidation() {
		assertThatThrownBy(() -> new SocialAccount(SocialProvider.KAKAO, " ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SocialAccount(SocialProvider.KAKAO, "a".repeat(65)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SocialAccount(null, "1")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new MemberId(0)).isInstanceOf(IllegalArgumentException.class);
	}

}
