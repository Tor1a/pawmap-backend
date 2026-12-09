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

class SearchLocationsServiceTest {

	private static final LocationCandidate REGION = LocationCandidate.region("서울 중구 명동",
			new Coordinates(37.5636, 126.9826));
	private static final LocationCandidate PLACE = LocationCandidate.place("명동성당", "서울 중구 명동길 74",
			new Coordinates(37.5633, 126.9873));

	@Test
	void 키가_없으면_Unavailable() {
		FakeSearcher searcher = new FakeSearcher(false);
		SearchLocationsService service = new SearchLocationsService(searcher);

		assertThatThrownBy(() -> service.search("명동"))
				.isInstanceOf(LocationSearchUnavailableException.class);
		assertThat(searcher.calls).isEmpty();
	}

	@Test
	void 검색어가_잘못되면_IAE() {
		FakeSearcher searcher = new FakeSearcher(true);
		SearchLocationsService service = new SearchLocationsService(searcher);

		assertThatThrownBy(() -> service.search("  ")).isInstanceOf(IllegalArgumentException.class);
		assertThat(searcher.calls).isEmpty();
	}

	@Test
	void 동네와_장소를_합쳐_Result로_변환한다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regions = List.of(REGION);
		searcher.places = List.of(PLACE);

		List<LocationCandidateResult> results = new SearchLocationsService(searcher).search("명동");

		assertThat(results).containsExactly(
				new LocationCandidateResult("REGION", "서울 중구 명동", null, 37.5636, 126.9826),
				new LocationCandidateResult("PLACE", "명동성당", "서울 중구 명동길 74", 37.5633, 126.9873));
		assertThat(searcher.calls).containsExactly("regions:5", "places:10");
	}

	@Test
	void 동네_검색이_실패하면_장소_결과만_준다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regionsFailure = new LocationSearchFailedException("boom");
		searcher.places = List.of(PLACE);

		List<LocationCandidateResult> results = new SearchLocationsService(searcher).search("명동");

		assertThat(results).extracting(LocationCandidateResult::name).containsExactly("명동성당");
	}

	@Test
	void 장소_검색이_실패하면_동네_결과만_준다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regions = List.of(REGION);
		searcher.placesFailure = new LocationSearchFailedException("boom");

		List<LocationCandidateResult> results = new SearchLocationsService(searcher).search("명동");

		assertThat(results).extracting(LocationCandidateResult::name).containsExactly("서울 중구 명동");
	}

	@Test
	void 둘_다_실패하면_Failed() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regionsFailure = new LocationSearchFailedException("boom");
		searcher.placesFailure = new LocationSearchFailedException("boom");

		assertThatThrownBy(() -> new SearchLocationsService(searcher).search("명동"))
				.isInstanceOf(LocationSearchFailedException.class);
	}

	private static class FakeSearcher implements LocationSearcher {

		final boolean available;
		final List<String> calls = new ArrayList<>();
		List<LocationCandidate> regions = List.of();
		List<LocationCandidate> places = List.of();
		RuntimeException regionsFailure;
		RuntimeException placesFailure;

		FakeSearcher(boolean available) {
			this.available = available;
		}

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public List<LocationCandidate> searchRegions(SearchKeyword keyword, int size) {
			calls.add("regions:" + size);
			if (regionsFailure != null) {
				throw regionsFailure;
			}
			return regions;
		}

		@Override
		public List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size) {
			calls.add("places:" + size);
			if (placesFailure != null) {
				throw placesFailure;
			}
			return places;
		}

		@Override
		public List<NearbyPlace> searchPlacesNear(SearchKeyword keyword, Coordinates center, int radiusMeters,
				int size) {
			throw new UnsupportedOperationException();
		}

	}

}
