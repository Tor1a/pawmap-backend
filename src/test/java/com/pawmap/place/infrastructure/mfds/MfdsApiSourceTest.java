package com.pawmap.place.infrastructure.mfds;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.pawmap.place.application.FetchedPlaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MfdsApiSourceTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private static final String ADDRESS = "서울특별시 중구 세종대로 110";

	private static MfdsProperties properties(Duration budget, int lookupsPerRun) {
		return new MfdsProperties("key", "http://localhost", "http://localhost/list", budget, lookupsPerRun);
	}

	private static final MfdsProperties PROPERTIES = properties(Duration.ofMinutes(40), 90);

	private static MfdsListRow row(String name) {
		return new MfdsListRow(name, "일반음식점", ADDRESS);
	}

	private static String id(String name) {
		return name + "|" + ADDRESS;
	}

	private static MfdsBusiness business(String name, String petYn) {
		return new MfdsBusiness("L-" + name, name, "일반음식점", ADDRESS, "126.9780", "37.5665", petYn, null,
				"2026-11-01 10:00:00");
	}

	private static MfdsBusinessClient.MfdsLookup found(String name) {
		return new MfdsBusinessClient.MfdsLookup(1, List.of(business(name, "Y")));
	}

	/** 엑셀 목록을 손으로 돌려준다. */
	static class FakeListClient extends MfdsListClient {

		final List<MfdsListRow> rows;
		RuntimeException failure;

		FakeListClient(List<MfdsListRow> rows) {
			super(RestClient.builder(), PROPERTIES);
			this.rows = rows;
		}

		@Override
		public MfdsList fetch() {
			if (failure != null) {
				throw failure;
			}
			return new MfdsList(rows, Optional.of(LocalDate.of(2026, 12, 1)));
		}

	}

	/** I1200 조회를 손으로 돌려주고 호출을 센다. */
	static class FakeBusinessClient extends MfdsBusinessClient {

		final List<String> calls = new ArrayList<>();
		Function<String, MfdsLookup> answer = MfdsApiSourceTest::found;
		Runnable onLookup = () -> {
		};

		FakeBusinessClient() {
			super(RestClient.builder(), PROPERTIES);
		}

		@Override
		public MfdsLookup lookup(String name) {
			calls.add(name);
			onLookup.run();
			return answer.apply(name);
		}

	}

	/** 조회마다 시간을 진행시킬 수 있는 Clock. */
	static class MovingClock extends Clock {

		/** epoch 0시: 조회 순서 회전 시작 위치가 0이다. */
		Instant now = Instant.EPOCH;

		@Override
		public ZoneId getZone() {
			return SEOUL;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}

	}

	private final MovingClock clock = new MovingClock();

	private final FakeBusinessClient lookups = new FakeBusinessClient();

	private MfdsApiSource source(List<MfdsListRow> rows) {
		return source(new FakeListClient(rows), PROPERTIES);
	}

	private MfdsApiSource source(FakeListClient list, MfdsProperties properties) {
		return new MfdsApiSource(list, lookups, properties, clock);
	}

	@Test
	void newRowIsLookedUpAndConverted() {
		FetchedPlaces fetched = source(List.of(row("가게"))).fetch(Map.of());

		assertThat(lookups.calls).containsExactly("가게");
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.places().get(0).evidence().sourceRecordId().value()).isEqualTo(id("가게"));
		assertThat(fetched.seenRecordIds()).containsExactly(id("가게"));
		assertThat(fetched.rawRows()).isEqualTo(1);
		assertThat(fetched.excluded()).isZero();
		assertThat(fetched.invalid()).isZero();
	}

	@Test
	void knownRowIsNotLookedUp() {
		FetchedPlaces fetched = source(List.of(row("가게"))).fetch(Map.of(id("가게"), LocalDate.of(2026, 11, 1)));

		assertThat(lookups.calls).isEmpty();
		assertThat(fetched.seenRecordIds()).containsExactly(id("가게"));
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void unmatchedIsExcludedAndNotSeen() {
		lookups.answer = name -> new MfdsBusinessClient.MfdsLookup(1, List.of(business(name, "N")));

		FetchedPlaces fetched = source(List.of(row("가게"))).fetch(Map.of());

		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).isEmpty();
		assertThat(fetched.places()).isEmpty();
		assertThat(fetched.invalid()).isZero();
	}

	@Test
	void tooManyResultsIsUnmatched() {
		lookups.answer = name -> new MfdsBusinessClient.MfdsLookup(101, List.of(business(name, "Y")));

		FetchedPlaces fetched = source(List.of(row("가게"))).fetch(Map.of());

		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).isEmpty();
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void apiExceptionStopsAndCountsRestInvalid() {
		lookups.answer = name -> {
			if (name.equals("둘")) {
				throw new MfdsApiException("식약처 결과 코드: INFO-320");
			}
			return found(name);
		};

		FetchedPlaces fetched = source(List.of(row("하나"), row("둘"), row("셋"))).fetch(Map.of());

		assertThat(lookups.calls).containsExactly("하나", "둘");
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.excluded()).isEqualTo(2);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).containsExactly(id("하나"));
	}

	@Test
	void threeConsecutiveLookupFailuresStop() {
		lookups.answer = name -> {
			throw new MfdsLookupException("식약처 조회 실패: HTTP 500");
		};

		FetchedPlaces fetched = source(List.of(row("1번"), row("2번"), row("3번"), row("4번"), row("5번")))
			.fetch(Map.of());

		assertThat(lookups.calls).containsExactly("1번", "2번", "3번");
		assertThat(fetched.excluded()).isEqualTo(5);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).isEmpty();
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void lookupFailureCounterResetsOnSuccess() {
		List<String> failing = List.of("1번", "2번", "4번", "5번");
		lookups.answer = name -> {
			if (failing.contains(name)) {
				throw new MfdsLookupException("식약처 조회 실패: HTTP 500");
			}
			return found(name);
		};

		FetchedPlaces fetched = source(
				List.of(row("1번"), row("2번"), row("3번"), row("4번"), row("5번"), row("6번")))
			.fetch(Map.of());

		assertThat(lookups.calls).containsExactly("1번", "2번", "3번", "4번", "5번", "6번");
		assertThat(fetched.places()).hasSize(2);
		assertThat(fetched.excluded()).isEqualTo(4);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder(id("3번"), id("6번"));
	}

	@Test
	void lookupsPerRunCapStops() {
		FetchedPlaces fetched = source(new FakeListClient(List.of(row("1번"), row("2번"), row("3번"), row("4번"))),
				properties(Duration.ofMinutes(40), 2))
			.fetch(Map.of());

		assertThat(lookups.calls).containsExactly("1번", "2번");
		assertThat(fetched.places()).hasSize(2);
		assertThat(fetched.excluded()).isEqualTo(2);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder(id("1번"), id("2번"));
	}

	@Test
	void zeroLookupsPerRunLooksUpNothing() {
		FetchedPlaces fetched = source(new FakeListClient(List.of(row("1번"), row("2번"))),
				properties(Duration.ofMinutes(40), 0))
			.fetch(Map.of(id("2번"), LocalDate.of(2026, 11, 1)));

		assertThat(lookups.calls).isEmpty();
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).containsExactly(id("2번"));
	}

	@Test
	void budgetExceededStopsLookupsAndCountsRestInvalid() {
		lookups.onLookup = () -> clock.now = clock.now.plusSeconds(40);

		FetchedPlaces fetched = source(new FakeListClient(List.of(row("1번"), row("2번"), row("3번"), row("4번"))),
				properties(Duration.ofMinutes(1), 90))
			.fetch(Map.of());

		assertThat(lookups.calls).containsExactly("1번", "2번");
		assertThat(fetched.places()).hasSize(2);
		assertThat(fetched.excluded()).isEqualTo(2);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder(id("1번"), id("2번"));
	}

	@Test
	void rotationStartsAtHourOffset() {
		clock.now = Instant.ofEpochSecond(3600);

		FetchedPlaces fetched = source(
				new FakeListClient(List.of(row("0번"), row("1번"), row("2번"), row("3번"), row("4번"))),
				properties(Duration.ofMinutes(40), 2))
			.fetch(Map.of());

		// epoch 1시 × 2 mod 5 = 2
		assertThat(lookups.calls).containsExactly("2번", "3번");
		assertThat(fetched.excluded()).isEqualTo(3);
	}

	@Test
	void rotationWrapsAround() {
		clock.now = Instant.ofEpochSecond(2 * 3600);

		source(new FakeListClient(List.of(row("0번"), row("1번"), row("2번"))), properties(Duration.ofMinutes(40), 2))
			.fetch(Map.of());

		// epoch 2시 × 2 mod 3 = 1, 이어서 2 (상한 2)
		assertThat(lookups.calls).containsExactly("1번", "2번");
	}

	@Test
	void persistentUnmatchedDoesNotBlockRemoval() {
		lookups.answer = name -> new MfdsBusinessClient.MfdsLookup(1, List.of(business(name, "N")));

		FetchedPlaces fetched = source(
				new FakeListClient(List.of(row("알던곳"), row("1번"), row("2번"), row("3번"), row("4번"))),
				properties(Duration.ofMinutes(40), 2))
			.fetch(Map.of(id("알던곳"), LocalDate.of(2026, 11, 1)));

		assertThat(lookups.calls).hasSize(2);
		assertThat(fetched.invalid()).isZero();
		assertThat(fetched.excluded()).isEqualTo(4);
		assertThat(fetched.seenRecordIds()).containsExactly(id("알던곳"));
	}

	@Test
	void duplicateRecordIdCountsExcluded() {
		FetchedPlaces fetched = source(List.of(row("가게"), row("가게"))).fetch(Map.of());

		assertThat(lookups.calls).containsExactly("가게");
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.rawRows()).isEqualTo(2);
	}

	@Test
	void excludedAndInvalidRowsAreCountedWithoutLookup() {
		FetchedPlaces fetched = source(List.of(new MfdsListRow("술집", "유흥주점영업", ADDRESS),
				new MfdsListRow("", "일반음식점", ADDRESS)))
			.fetch(Map.of());

		assertThat(lookups.calls).isEmpty();
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.invalid()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).isEmpty();
	}

	@Test
	void listFailurePropagates() {
		FakeListClient list = new FakeListClient(List.of());
		list.failure = new MfdsApiException("식약처 목록 머리글이 예상과 다릅니다");

		assertThatThrownBy(() -> source(list, PROPERTIES).fetch(Map.of())).isInstanceOf(MfdsApiException.class);
		assertThat(lookups.calls).isEmpty();
	}

	@Test
	void availableOnlyWithApiKey() {
		FakeListClient list = new FakeListClient(List.of());
		assertThat(source(list, PROPERTIES).isAvailable()).isTrue();
		assertThat(source(list, new MfdsProperties(" ", "b", "l", Duration.ofMinutes(1), 1)).isAvailable()).isFalse();
		assertThat(source(list, new MfdsProperties(null, "b", "l", Duration.ofMinutes(1), 1)).isAvailable()).isFalse();
	}

}
