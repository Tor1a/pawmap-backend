package com.pawmap.place.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearchUnavailableException;
import com.pawmap.geocoding.application.NearbyPlaceResult;
import com.pawmap.geocoding.application.SearchNearbyPlacesService;
import com.pawmap.place.application.KakaoPlaceSearchUnavailableException;
import com.pawmap.place.domain.KakaoPlaceCandidate;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PlaceName;

class GeocodingKakaoPlaceSearchTest {

	private static final Location CENTER = new Location(37.5665, 126.9780);

	private final SearchNearbyPlacesService service = mock(SearchNearbyPlacesService.class);

	private final GeocodingKakaoPlaceSearch search = new GeocodingKakaoPlaceSearch(service);

	@Test
	void 사용_가능_여부를_geocoding_서비스에_묻는다() {
		when(service.isAvailable()).thenReturn(true);
		assertThat(search.isAvailable()).isTrue();

		when(service.isAvailable()).thenReturn(false);
		assertThat(search.isAvailable()).isFalse();
	}

	@Test
	void 결과를_순서대로_후보로_바꾼다() {
		when(service.search("알파카페", 37.5665, 126.9780, 200)).thenReturn(List.of(
				new NearbyPlaceResult("111", "알파카페 본점", 37.5666, 126.9781),
				new NearbyPlaceResult("222", "알파카페", 37.5670, 126.9785)));

		List<KakaoPlaceCandidate> candidates = search.searchNear(new PlaceName("알파카페"), CENTER, 200);

		assertThat(candidates).containsExactly(
				new KakaoPlaceCandidate(new KakaoPlaceId("111"), new PlaceName("알파카페 본점"),
						new Location(37.5666, 126.9781)),
				new KakaoPlaceCandidate(new KakaoPlaceId("222"), new PlaceName("알파카페"),
						new Location(37.5670, 126.9785)));
	}

	@Test
	void 장소_값_객체로_바꿀_수_없는_결과는_건너뛴다() {
		when(service.search("알파카페", 37.5665, 126.9780, 200)).thenReturn(List.of(
				new NearbyPlaceResult("abc", "숫자가 아닌 ID", 37.5666, 126.9781),
				new NearbyPlaceResult("333", " ", 37.5666, 126.9781),
				new NearbyPlaceResult("444", "가".repeat(PlaceName.MAX_LENGTH + 1), 37.5666, 126.9781),
				new NearbyPlaceResult("555", "좌표 이상", 91, 126.9781),
				new NearbyPlaceResult("666", "알파카페", 37.5666, 126.9781)));

		List<KakaoPlaceCandidate> candidates = search.searchNear(new PlaceName("알파카페"), CENTER, 200);

		assertThat(candidates).extracting(KakaoPlaceCandidate::kakaoPlaceId)
			.containsExactly(new KakaoPlaceId("666"));
	}

	@Test
	void 카카오_장애는_검색_불가_예외로_바꾼다() {
		when(service.search("알파카페", 37.5665, 126.9780, 200))
			.thenThrow(new LocationSearchFailedException("장애", true));

		assertThatThrownBy(() -> search.searchNear(new PlaceName("알파카페"), CENTER, 200))
			.isInstanceOf(KakaoPlaceSearchUnavailableException.class)
			.hasNoCause();
	}

	@Test
	void 설정이_없어졌으면_검색_불가_예외로_바꾼다() {
		when(service.search("알파카페", 37.5665, 126.9780, 200))
			.thenThrow(new LocationSearchUnavailableException("설정 없음"));

		assertThatThrownBy(() -> search.searchNear(new PlaceName("알파카페"), CENTER, 200))
			.isInstanceOf(KakaoPlaceSearchUnavailableException.class);
	}

	@Test
	void 장애가_아닌_검색_실패는_그대로_던진다() {
		LocationSearchFailedException failure = new LocationSearchFailedException("이 검색어만 실패", false);
		when(service.search("알파카페", 37.5665, 126.9780, 200)).thenThrow(failure);

		assertThatThrownBy(() -> search.searchNear(new PlaceName("알파카페"), CENTER, 200)).isSameAs(failure);
	}

	@Test
	void 그_밖의_예외도_그대로_던진다() {
		IllegalArgumentException failure = new IllegalArgumentException("반경 오류");
		when(service.search("알파카페", 37.5665, 126.9780, 200)).thenThrow(failure);

		assertThatThrownBy(() -> search.searchNear(new PlaceName("알파카페"), CENTER, 200)).isSameAs(failure);
	}

}
