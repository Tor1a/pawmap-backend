package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NearbyPlaceTest {

	private final Coordinates c = new Coordinates(37.56, 126.98);

	@Test
	void 아이디와_이름은_앞뒤_공백을_제거한다() {
		NearbyPlace place = new NearbyPlace(" 12345 ", " 명동성당 ", c);

		assertThat(place.kakaoPlaceId()).isEqualTo("12345");
		assertThat(place.name()).isEqualTo("명동성당");
		assertThat(place.coordinates()).isEqualTo(c);
	}

	@Test
	void 아이디가_비었거나_숫자가_아니면_거절한다() {
		assertThatThrownBy(() -> new NearbyPlace(null, "a", c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new NearbyPlace("  ", "a", c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new NearbyPlace("12a", "a", c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new NearbyPlace("-1", "a", c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new NearbyPlace("١٢٣", "a", c)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 이름이_비면_거절한다() {
		assertThatThrownBy(() -> new NearbyPlace("1", null, c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new NearbyPlace("1", "  ", c)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 좌표가_null이면_거절한다() {
		assertThatThrownBy(() -> new NearbyPlace("1", "a", null)).isInstanceOf(NullPointerException.class);
	}

}
