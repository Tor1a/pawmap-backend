package com.pawmap.place.infrastructure.kcisa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class KcisaApiSourceTest {

	private static KcisaApiSource source(String key) {
		return new KcisaApiSource(mock(KcisaApiClient.class), new KcisaProperties(key, "https://api.test", "/x", 2));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "  " })
	void 인증키가_비어_있으면_쓸_수_없다(String key) {
		assertThat(source(key).isAvailable()).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc%2B" })
	void 인증키가_있으면_쓸_수_있다(String key) {
		assertThat(source(key).isAvailable()).isTrue();
	}

}
