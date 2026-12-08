package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class LocationCandidatesTest {

	private static LocationCandidate region(String name, double lat, double lng) {
		return LocationCandidate.region(name, new Coordinates(lat, lng));
	}

	private static LocationCandidate place(String name, double lat, double lng) {
		return LocationCandidate.place(name, "주소", new Coordinates(lat, lng));
	}

	@Test
	void 동네_결과를_먼저_장소_결과를_뒤에_둔다() {
		var r1 = region("명동", 37.1, 127.1);
		var p1 = place("가", 37.2, 127.2);
		var p2 = place("나", 37.3, 127.3);

		assertThat(LocationCandidates.merge(List.of(r1), List.of(p1, p2), 10)).containsExactly(r1, p1, p2);
	}

	@Test
	void 각_결과의_순서를_유지한다() {
		var r1 = region("b", 37.1, 127.1);
		var r2 = region("a", 37.2, 127.2);
		var p1 = place("d", 37.3, 127.3);
		var p2 = place("c", 37.4, 127.4);

		assertThat(LocationCandidates.merge(List.of(r1, r2), List.of(p1, p2), 10)).containsExactly(r1, r2, p1, p2);
	}

	@Test
	void 이름과_소수_4자리_좌표가_같으면_먼저_나온_것만_남긴다() {
		var r = region("서울 중구 명동", 37.56361, 126.98262);
		var p = place("서울 중구 명동", 37.56364, 126.98258);
		var far = place("서울 중구 명동", 37.5640, 126.98258);

		assertThat(LocationCandidates.merge(List.of(r), List.of(p), 10)).containsExactly(r);
		assertThat(LocationCandidates.merge(List.of(r), List.of(far), 10)).containsExactly(r, far);
	}

	@Test
	void 이름이_다르면_좌표가_같아도_둘_다_남긴다() {
		var r = region("명동", 37.5636, 126.9826);
		var p = place("명동성당", 37.5636, 126.9826);

		assertThat(LocationCandidates.merge(List.of(r), List.of(p), 10)).containsExactly(r, p);
	}

	@Test
	void limit개로_자른다() {
		List<LocationCandidate> regions = IntStream.range(0, 5).mapToObj(i -> region("r" + i, 37 + i * 0.01, 127)).toList();
		List<LocationCandidate> places = IntStream.range(0, 10).mapToObj(i -> place("p" + i, 36 + i * 0.01, 127)).toList();

		List<LocationCandidate> merged = LocationCandidates.merge(regions, places, 10);

		assertThat(merged).hasSize(10);
		assertThat(merged.subList(0, 5)).allMatch(c -> c.kind() == CandidateKind.REGION);
		assertThat(merged.subList(5, 10)).allMatch(c -> c.kind() == CandidateKind.PLACE);
		assertThat(merged.get(9).name()).isEqualTo("p4");
	}

	@Test
	void 한쪽이_비어도_동작한다() {
		var p = place("가", 37.2, 127.2);
		var r = region("나", 37.1, 127.1);

		assertThat(LocationCandidates.merge(List.of(), List.of(p), 10)).containsExactly(p);
		assertThat(LocationCandidates.merge(List.of(r), List.of(), 10)).containsExactly(r);
		assertThat(LocationCandidates.merge(List.of(), List.of(), 10)).isEmpty();
	}

}
