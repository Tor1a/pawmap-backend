package com.pawmap.place.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectTest {

	@Test
	void Location은_경계값을_허용한다() {
		assertThat(new Location(90, 180)).isEqualTo(new Location(90, 180));
		assertThat(new Location(-90, -180).lat()).isEqualTo(-90);
	}

	@ParameterizedTest
	@ValueSource(doubles = { -90.0001, 90.0001, Double.NaN })
	void Location은_범위를_벗어난_위도를_거부한다(double lat) {
		assertThatThrownBy(() -> new Location(lat, 0)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(doubles = { -180.0001, 180.0001, Double.NaN })
	void Location은_범위를_벗어난_경도를_거부한다(double lng) {
		assertThatThrownBy(() -> new Location(0, lng)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void Location_거리는_미터_단위_구면거리다() {
		Location cityHall = new Location(37.5665, 126.9780);

		assertThat(cityHall.distanceMetersTo(cityHall)).isZero();
		// 위도 0.0045도 ≈ 500.4m
		assertThat(cityHall.distanceMetersTo(new Location(37.5665 + 0.0045, 126.9780))).isBetween(499.0, 502.0);
		// 서울시청 → 부산시청 약 325km
		assertThat(cityHall.distanceMetersTo(new Location(35.1798, 129.0750))).isBetween(320_000.0, 330_000.0);
	}

	@Test
	void SourceRecordId는_앞뒤_공백을_제거하고_빈_값과_너무_긴_값을_거부한다() {
		assertThat(new SourceRecordId(" 126508 ").value()).isEqualTo("126508");
		assertThatThrownBy(() -> new SourceRecordId(" ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceRecordId(null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new SourceRecordId("1".repeat(SourceRecordId.MAX_LENGTH + 1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, -1 })
	void SearchRadius는_양수만_허용한다(int meters) {
		assertThatThrownBy(() -> new SearchRadius(meters)).isInstanceOf(IllegalArgumentException.class);
		assertThat(new SearchRadius(1).meters()).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(longs = { 0, -1 })
	void PlaceId는_양수만_허용한다(long value) {
		assertThat(PlaceId.isValid(value)).isFalse();
		assertThatThrownBy(() -> new PlaceId(value)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void PlaceId_isValid는_생성자와_같은_규칙() {
		assertThat(PlaceId.isValid(1)).isTrue();
		assertThat(new PlaceId(1).value()).isEqualTo(1);
	}

	@Test
	void PlaceName은_앞뒤_공백을_제거하고_빈_값과_너무_긴_값을_거부한다() {
		assertThat(new PlaceName("  멍멍 카페 ").value()).isEqualTo("멍멍 카페");
		assertThatThrownBy(() -> new PlaceName(" ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PlaceName(null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PlaceName("가".repeat(PlaceName.MAX_LENGTH + 1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void Address는_빈_값과_너무_긴_값을_거부한다() {
		assertThat(new Address(" 서울 ").value()).isEqualTo("서울");
		assertThatThrownBy(() -> new Address("")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Address("가".repeat(Address.MAX_LENGTH + 1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
