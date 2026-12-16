package com.pawmap.geocoding.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.NearbyPlace;
import com.pawmap.geocoding.domain.PlaceKind;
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
		assertThat(searcher.calls).containsExactly("regions:5", "places:15");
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

	@Test
	void 장소_후보에서_가게는_빼고_동네와_다른_장소는_남긴다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regions = List.of(REGION);
		searcher.places = List.of(
				LocationCandidate.place("가나카페 본점", "a", new Coordinates(37.1, 127.1), PlaceKind.STORE),
				LocationCandidate.place("다라역", "b", new Coordinates(37.2, 127.2), PlaceKind.STATION),
				LocationCandidate.place("마바호텔", "c", new Coordinates(37.3, 127.3), PlaceKind.LODGING));

		List<LocationCandidateResult> results = new SearchLocationsService(searcher).search("서울");

		assertThat(results).extracting(LocationCandidateResult::name).containsExactly("서울 중구 명동", "다라역", "마바호텔");
	}

	@Test
	void 가게는_자르기_전에_빠져_가게가_열_개_안의_자리를_차지하지_않는다() {
		FakeSearcher searcher = new FakeSearcher(true);
		List<LocationCandidate> regions = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			regions.add(LocationCandidate.region("동네" + i, new Coordinates(37.0 + i * 0.01, 127.0)));
		}
		searcher.regions = regions;
		List<LocationCandidate> places = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			places.add(LocationCandidate.place("가게" + i, "a", new Coordinates(36.0 + i * 0.01, 127.0),
					PlaceKind.STORE));
		}
		for (int i = 0; i < 7; i++) {
			places.add(LocationCandidate.place("명소" + i, "a", new Coordinates(35.0 + i * 0.01, 127.0),
					PlaceKind.TOURIST_SPOT));
		}
		searcher.places = places;

		List<LocationCandidateResult> results = new SearchLocationsService(searcher).search("서울");

		assertThat(results).extracting(LocationCandidateResult::name).containsExactly("동네0", "동네1", "동네2", "동네3",
				"동네4", "명소0", "명소1", "명소2", "명소3", "명소4");
	}

	@Test
	void 장소가_전부_가게면_동네만_주고_실패가_아니다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.regions = List.of(REGION);
		searcher.places = List.of(
				LocationCandidate.place("가나카페", "a", new Coordinates(37.1, 127.1), PlaceKind.STORE));

		assertThat(new SearchLocationsService(searcher).search("가나카페 본점")).extracting(LocationCandidateResult::name)
			.containsExactly("서울 중구 명동");
	}

	@Test
	void 동네도_없고_장소가_전부_가게면_빈_목록이다() {
		FakeSearcher searcher = new FakeSearcher(true);
		searcher.places = List.of(
				LocationCandidate.place("가나카페", "a", new Coordinates(37.1, 127.1), PlaceKind.STORE));

		assertThat(new SearchLocationsService(searcher).search("가나카페 본점")).isEmpty();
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
