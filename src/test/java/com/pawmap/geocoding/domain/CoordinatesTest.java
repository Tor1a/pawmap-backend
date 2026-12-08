package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CoordinatesTest {

	@Test
	void 범위_경계는_허용한다() {
		assertThatCode(() -> new Coordinates(-90, -180)).doesNotThrowAnyException();
		assertThatCode(() -> new Coordinates(90, 180)).doesNotThrowAnyException();
	}

	@Test
	void 범위_밖이나_NaN은_거절한다() {
		assertThatThrownBy(() -> new Coordinates(90.0001, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Coordinates(0, -180.0001)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Coordinates(Double.NaN, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Coordinates(0, Double.NaN)).isInstanceOf(IllegalArgumentException.class);
	}

}
