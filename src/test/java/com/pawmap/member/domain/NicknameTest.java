package com.pawmap.member.domain;

import java.util.Random;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NicknameTest {

	private final Random random = new Random(1);

	@Test
	void nicknameFallbacks() {
		assertThat(Nickname.fromProvider(null, random).value()).matches("^멍냥이\\d{4}$");
		assertThat(Nickname.fromProvider("  ", random).value()).matches("^멍냥이\\d{4}$");
		assertThat(Nickname.fromProvider("가".repeat(21), random).value()).matches("^멍냥이\\d{4}$");
		assertThat(Nickname.fromProvider("  초코맘 ", random).value()).isEqualTo("초코맘");
		assertThat(Nickname.fromProvider("🐶초코", random).value()).isEqualTo("🐶초코");
	}

	@Test
	void fallbackSuffixIsInRange() {
		for (int i = 0; i < 200; i++) {
			int n = Integer.parseInt(Nickname.fromProvider(null, random).value().substring(3));
			assertThat(n).isBetween(1000, 9999);
		}
	}

	@Test
	void rejectsInvalid() {
		assertThatThrownBy(() -> new Nickname("")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Nickname("가".repeat(21))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Nickname(null)).isInstanceOf(IllegalArgumentException.class);
	}

}
