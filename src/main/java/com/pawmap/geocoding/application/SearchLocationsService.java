package com.pawmap.geocoding.application;

import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.LocationCandidates;
import com.pawmap.geocoding.domain.SearchKeyword;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 검색어로 동네와 장소 후보를 찾아 합친다. 한쪽 검색이 실패해도 남은 쪽 결과를 돌려준다.
 */
@Service
public class SearchLocationsService {

	static final int REGION_SIZE = 5;
	static final int PLACE_SIZE = 15; // 카카오 최대. 가게를 뺀 뒤 동네 후보와 합쳐 10개로 자른다

	private static final Logger log = LoggerFactory.getLogger(SearchLocationsService.class);

	private final LocationSearcher searcher;

	public SearchLocationsService(LocationSearcher searcher) {
		this.searcher = searcher;
	}

	public List<LocationCandidateResult> search(String rawKeyword) {
		SearchKeyword keyword = new SearchKeyword(rawKeyword);
		if (!searcher.isAvailable()) {
			throw new LocationSearchUnavailableException("위치 검색이 설정되지 않았습니다");
		}
		List<LocationCandidate> regions = attempt("주소", () -> searcher.searchRegions(keyword, REGION_SIZE));
		List<LocationCandidate> places = attempt("키워드", () -> searcher.searchPlaces(keyword, PLACE_SIZE));
		if (regions == null && places == null) {
			throw new LocationSearchFailedException("위치 검색에 모두 실패했습니다");
		}
		// 가게는 합치기 전에 뺀다. 그래야 가게가 10개 안의 자리를 차지하지 않는다.
		List<LocationCandidate> keptPlaces = places == null ? List.of() : LocationCandidates.excludeStores(places);
		return LocationCandidates.merge(regions == null ? List.of() : regions, keptPlaces, LocationCandidates.MAX)
				.stream().map(LocationCandidateResult::from).toList();
	}

	/** 실패하면 null. 예외 메시지는 키·외부 응답이 섞일 수 있어 클래스명만 남긴다. */
	private List<LocationCandidate> attempt(String label, Supplier<List<LocationCandidate>> search) {
		try {
			return search.get();
		}
		catch (RuntimeException e) {
			log.warn("{} 검색 실패: {}", label, e.getClass().getSimpleName());
			return null;
		}
	}
}
