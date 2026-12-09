package com.pawmap.geocoding.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.NearbyPlace;
import com.pawmap.geocoding.domain.SearchKeyword;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SearchNearbyPlacesServiceTest {

	@Test
	void 가까운_순서_그대로_Result로_변환하고_검색_조건을_넘긴다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.nearby = List.of(new NearbyPlace("111", "가까운 카페", new Coordinates(37.5, 127.0)),
				new NearbyPlace("222", "먼 카페", new Coordinates(37.51, 127.01)));

		List<NearbyPlaceResult> results = new SearchNearbyPlacesService(searcher).search(" 카페 ", 37.5, 127.0, 200);

		assertThat(results).containsExactly(new NearbyPlaceResult("111", "가까운 카페", 37.5, 127.0),
				new NearbyPlaceResult("222", "먼 카페", 37.51, 127.01));
		assertThat(searcher.calls).containsExactly("nearby:카페:37.5:127.0:200:15");
	}

	@Test
	void 검색어가_올바르지_않으면_검색하지_않고_빈_목록() {
		FakeSearcher searcher = new FakeSearcher(true);
		SearchNearbyPlacesService service = new SearchNearbyPlacesService(searcher);

		assertThat(service.search(null, 37.5, 127.0, 200)).isEmpty();
		assertThat(service.search("  ", 37.5, 127.0, 200)).isEmpty();
		assertThat(service.search("가".repeat(SearchKeyword.MAX_LENGTH + 1), 37.5, 127.0, 200)).isEmpty();
		assertThat(searcher.calls).isEmpty();
	}

	@Test
	void 키가_없으면_Unavailable() {
		FakeSearcher searcher = new FakeSearcher(false);
		SearchNearbyPlacesService service = new SearchNearbyPlacesService(searcher);

		assertThat(service.isAvailable()).isFalse();
		assertThatThrownBy(() -> service.search("카페", 37.5, 127.0, 200))
			.isInstanceOf(LocationSearchUnavailableException.class);
		assertThat(searcher.calls).isEmpty();
	}

	@Test
	void 키가_있으면_사용할_수_있다() {
		assertThat(new SearchNearbyPlacesService(new FakeSearcher(true)).isAvailable()).isTrue();
	}

	@Test
	void 검색_실패는_그대로_던진다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.nearbyFailure = new LocationSearchFailedException("boom");

		assertThatThrownBy(() -> new SearchNearbyPlacesService(searcher).search("카페", 37.5, 127.0, 200))
			.isSameAs(searcher.nearbyFailure);
	}

	private static class FakeSearcher implements LocationSearcher {

		final boolean available;
		final List<String> calls = new ArrayList<>();
		List<NearbyPlace> nearby = List.of();
		RuntimeException nearbyFailure;

		FakeSearcher(boolean available) {
			this.available = available;
		}

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public List<LocationCandidate> searchRegions(SearchKeyword keyword, int size) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<NearbyPlace> searchPlacesNear(SearchKeyword keyword, Coordinates center, int radiusMeters,
				int size) {
			calls.add("nearby:" + keyword.value() + ":" + center.lat() + ":" + center.lng() + ":" + radiusMeters + ":"
					+ size);
			if (nearbyFailure != null) {
				throw nearbyFailure;
			}
			return nearby;
		}

	}

}
