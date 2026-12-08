package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LocationCandidateTest {

	private final Coordinates c = new Coordinates(37.56, 126.98);

	@Test
	void REGION은_주소를_가질_수_없다() {
		assertThatThrownBy(() -> new LocationCandidate(CandidateKind.REGION, "명동", "서울", c))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 공백_주소는_null로_정규화한다() {
		assertThat(LocationCandidate.place("명동성당", "  ", c).address()).isNull();
	}

	@Test
	void 이름과_주소는_앞뒤_공백을_제거한다() {
		LocationCandidate p = LocationCandidate.place(" 명동성당 ", " 서울 중구 ", c);
		assertThat(p.name()).isEqualTo("명동성당");
		assertThat(p.address()).isEqualTo("서울 중구");
		assertThat(LocationCandidate.region(" 명동 ", c).kind()).isEqualTo(CandidateKind.REGION);
	}

	@Test
	void 이름이_비면_거절한다() {
		assertThatThrownBy(() -> LocationCandidate.region(null, c)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> LocationCandidate.region("  ", c)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 종류와_좌표가_null이면_거절한다() {
		assertThatThrownBy(() -> new LocationCandidate(null, "a", null, c)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> LocationCandidate.region("a", null)).isInstanceOf(NullPointerException.class);
	}

}
