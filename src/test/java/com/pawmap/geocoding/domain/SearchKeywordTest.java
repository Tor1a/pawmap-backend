package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class SearchKeywordTest {

	@Test
	void 앞뒤_공백을_제거한다() {
		assertThat(new SearchKeyword(" 명동 ").value()).isEqualTo("명동");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "  ", "\t" })
	void 빈_값이나_공백뿐이면_거절한다(String raw) {
		assertThatThrownBy(() -> new SearchKeyword(raw)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 오십자까지_허용하고_오십일자는_거절한다() {
		assertThat(new SearchKeyword("가".repeat(50)).value()).hasSize(50);
		assertThatThrownBy(() -> new SearchKeyword("가".repeat(51))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 공백_제거_후_길이를_본다() {
		assertThat(new SearchKeyword(" " + "가".repeat(50) + " ").value()).hasSize(50);
	}

}
