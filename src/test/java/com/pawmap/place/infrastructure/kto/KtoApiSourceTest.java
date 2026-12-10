package com.pawmap.place.infrastructure.kto;

import java.time.Duration;
import java.time.LocalDate;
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

class KtoApiSourceTest {

	private static final KtoProperties PROPERTIES = new KtoProperties("key", "http://localhost");

	private static KtoListItem item(String id, String lcls1, String modified) {
		return item(id, lcls1, modified, lcls1 + "05");
	}

	private static KtoListItem item(String id, String lcls1, String modified, String lcls2) {
		return new KtoListItem(id, "장소" + id, "서울특별시 중구 세종대로 110", null, "126.9780", "37.5665", modified, lcls1,
				lcls2, lcls2 + "01");
	}

	private static KtoPetDetail detail(String id) {
		return new KtoPetDetail(id, "전구역 동반가능", "5kg 이하", "목줄 착용", null, null);
	}

	/** 목록과 상세를 손으로 돌려주고 상세 호출을 센다. */
	static class FakeClient extends KtoApiClient {

		final List<KtoListItem> list;
		final List<String> detailCalls = new ArrayList<>();
		Optional<KtoPetDetail> detail = Optional.empty();
		Function<String, Optional<KtoPetDetail>> detailFor = id -> detail;

		FakeClient(List<KtoListItem> list) {
			super(RestClient.builder(), PROPERTIES);
			this.list = list;
		}

		@Override
		public List<KtoListItem> fetchList() {
			return list;
		}

		@Override
		public Optional<KtoPetDetail> fetchDetail(String contentId) {
			detailCalls.add(contentId);
			return detailFor.apply(contentId);
		}

	}

	private static KtoApiSource source(FakeClient client) {
		return new KtoApiSource(client, PROPERTIES, Duration.ZERO);
	}

	@Test
	void 새_레코드는_상세를_부른다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));
		client.detail = Optional.of(detail("1"));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).containsExactly("1");
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.seenRecordIds()).containsExactly("1");
		assertThat(fetched.rawRows()).isEqualTo(1);
	}

	@Test
	void recordLevelMissingDetailContinues() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559"),
				item("2", "FD", "20260316103559"), item("3", "FD", "20260316103559")));
		client.detailFor = id -> id.equals("2") ? Optional.empty() : Optional.of(detail(id));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).containsExactly("1", "2", "3");
		assertThat(fetched.places()).extracting(p -> p.evidence().sourceRecordId().value())
				.containsExactly("1", "3");
		assertThat(fetched.invalid()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder("1", "2", "3");
	}

	@Test
	void unchangedRowWithMissingCoordinatesCountsInvalid() {
		KtoListItem row = new KtoListItem("1", "장소1", "서울특별시 중구 세종대로 110", null, "", "37.5665", "20260316103559",
				"FD", "FD05", "FD0501");
		FakeClient client = new FakeClient(List.of(row));

		FetchedPlaces fetched = source(client).fetch(Map.of("1", LocalDate.of(2026, 3, 16)));

		assertThat(client.detailCalls).isEmpty();
		assertThat(fetched.invalid()).isEqualTo(1);
		assertThat(fetched.places()).isEmpty();
		assertThat(fetched.seenRecordIds()).containsExactly("1");
	}

	@Test
	void 같은_날_수정된_레코드는_상세를_건너뛴다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));

		FetchedPlaces fetched = source(client).fetch(Map.of("1", LocalDate.of(2026, 3, 16)));

		assertThat(client.detailCalls).isEmpty();
		assertThat(fetched.seenRecordIds()).containsExactly("1");
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void 더_최근에_수정된_레코드는_상세를_부른다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));
		client.detail = Optional.of(detail("1"));

		FetchedPlaces fetched = source(client).fetch(Map.of("1", LocalDate.of(2026, 3, 15)));

		assertThat(client.detailCalls).containsExactly("1");
		assertThat(fetched.places()).hasSize(1);
	}

	@Test
	void 후보가_아닌_행은_상세를_부르지_않는다() {
		FakeClient client = new FakeClient(List.of(item("1", "SH", "20260316103559", "SH04")));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).isEmpty();
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).isEmpty();
	}

	@Test
	void 상세가_비면_깨진_행으로_세고_봤음으로_센다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(fetched.invalid()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).containsExactly("1");
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void 알려진_레코드의_상세가_제외로_판정되면_봤음에_넣지_않는다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));
		client.detail = Optional.of(new KtoPetDetail("1", "전구역 동반가능", "보조견 동반 입장 가능", null, null, null));

		FetchedPlaces fetched = source(client).fetch(Map.of("1", LocalDate.of(2026, 3, 15)));

		assertThat(client.detailCalls).containsExactly("1");
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).doesNotContain("1");
		assertThat(fetched.places()).isEmpty();
	}

	@Test
	void 수정일을_읽지_못하면_깨진_행이고_상세를_부르지_않는다() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "xx")));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).isEmpty();
		assertThat(fetched.invalid()).isEqualTo(1);
		assertThat(fetched.seenRecordIds()).isEmpty();
	}

	@Test
	void 같은_contentid가_두_번_나오면_두_번째는_제외로_센다() {
		FakeClient client = new FakeClient(
				List.of(item("1", "FD", "20260316103559"), item("1", "FD", "20260316103559")));
		client.detail = Optional.of(detail("1"));

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).containsExactly("1");
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.excluded()).isEqualTo(1);
		assertThat(fetched.rawRows()).isEqualTo(2);
	}

	@Test
	void detailFailureKeepsFetchedAndCountsRestInvalid() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559"),
				item("2", "FD", "20260316103559"), item("3", "FD", "20260316103559")));
		client.detailFor = id -> {
			if (id.equals("2")) {
				throw new KtoApiException("한도 초과");
			}
			return Optional.of(detail(id));
		};

		FetchedPlaces fetched = source(client).fetch(Map.of());

		assertThat(client.detailCalls).containsExactly("1", "2");
		assertThat(fetched.places()).hasSize(1);
		assertThat(fetched.invalid()).isEqualTo(2);
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder("1", "2", "3");
	}

	@Test
	void detailFailureStillSkipsUnchangedNormally() {
		FakeClient client = new FakeClient(List.of(item("A", "FD", "20260316103559"),
				item("B", "FD", "20260316103559"), item("C", "FD", "20260316103559")));
		client.detailFor = id -> {
			throw new KtoApiException("한도 초과");
		};

		FetchedPlaces fetched = source(client).fetch(Map.of("B", LocalDate.of(2026, 3, 16)));

		assertThat(client.detailCalls).containsExactly("A");
		assertThat(fetched.places()).isEmpty();
		assertThat(fetched.invalid()).isEqualTo(2);
		assertThat(fetched.seenRecordIds()).containsExactlyInAnyOrder("A", "B", "C");
	}

	@Test
	void interruptedSleepFailsAndRestoresInterruptFlag() {
		FakeClient client = new FakeClient(List.of(item("1", "FD", "20260316103559")));
		client.detail = Optional.of(detail("1"));
		KtoApiSource interval = new KtoApiSource(client, PROPERTIES, Duration.ofMillis(50));

		Thread.currentThread().interrupt();
		try {
			assertThatThrownBy(() -> interval.fetch(Map.of())).isInstanceOf(KtoApiException.class);
			assertThat(Thread.interrupted()).isTrue();
		}
		finally {
			Thread.interrupted();
		}
	}

	@Test
	void listFailurePropagates() {
		FakeClient client = new FakeClient(List.of()) {
			@Override
			public List<KtoListItem> fetchList() {
				throw new KtoApiException("목록 실패");
			}
		};

		assertThatThrownBy(() -> source(client).fetch(Map.of())).isInstanceOf(KtoApiException.class);
	}

	@Test
	void 인증키가_비어_있으면_사용할_수_없다() {
		KtoApiSource blank = new KtoApiSource(new FakeClient(List.of()), new KtoProperties(" ", "http://localhost"),
				Duration.ZERO);

		assertThat(blank.isAvailable()).isFalse();
		assertThat(source(new FakeClient(List.of())).isAvailable()).isTrue();
	}

}
