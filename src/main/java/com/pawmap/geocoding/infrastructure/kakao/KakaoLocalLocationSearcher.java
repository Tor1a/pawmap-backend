package com.pawmap.geocoding.infrastructure.kakao;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearcher;
import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.SearchKeyword;

/**
 * 카카오 로컬 REST API(주소 검색, 키워드 검색)로 위치 후보를 찾는다.
 */
public class KakaoLocalLocationSearcher implements LocationSearcher {

	private static final String ADDRESS_PATH = "/v2/local/search/address.json";
	private static final String KEYWORD_PATH = "/v2/local/search/keyword.json";

	private final RestClient restClient;
	private final KakaoLocalProperties properties;

	public KakaoLocalLocationSearcher(RestClient.Builder builder, KakaoLocalProperties properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	@Override
	public boolean isAvailable() {
		return properties.restApiKey() != null && !properties.restApiKey().isBlank();
	}

	@Override
	public List<LocationCandidate> searchRegions(SearchKeyword keyword, int size) {
		KakaoAddressResponse body = call("주소", ADDRESS_PATH, keyword, size, KakaoAddressResponse.class);
		List<LocationCandidate> result = new ArrayList<>();
		if (body == null || body.documents() == null) {
			return result;
		}
		for (KakaoAddressResponse.Document document : body.documents()) {
			if (document == null) {
				continue;
			}
			try {
				result.add(LocationCandidate.region(document.addressName(), coordinates(document.x(), document.y())));
			}
			catch (IllegalArgumentException | NullPointerException e) {
				// 좌표·이름이 올바르지 않은 문서는 건너뛴다.
			}
		}
		return result;
	}

	@Override
	public List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size) {
		KakaoKeywordResponse body = call("키워드", KEYWORD_PATH, keyword, size, KakaoKeywordResponse.class);
		List<LocationCandidate> result = new ArrayList<>();
		if (body == null || body.documents() == null) {
			return result;
		}
		for (KakaoKeywordResponse.Document document : body.documents()) {
			if (document == null) {
				continue;
			}
			try {
				String address = isBlank(document.roadAddressName()) ? document.addressName()
						: document.roadAddressName();
				result.add(LocationCandidate.place(document.placeName(), address,
						coordinates(document.x(), document.y())));
			}
			catch (IllegalArgumentException | NullPointerException e) {
				// 좌표·이름이 올바르지 않은 문서는 건너뛴다.
			}
		}
		return result;
	}

	private <T> T call(String kind, String path, SearchKeyword keyword, int size, Class<T> type) {
		// 검색어는 URI 변수로 넣어 예약 문자(&, +, #, 공백)까지 모두 퍼센트 인코딩한다.
		URI uri = UriComponentsBuilder.fromUriString(properties.baseUrl() + path)
			.queryParam("query", "{query}")
			.queryParam("size", size)
			.encode()
			.build(Map.of("query", keyword.value()));
		try {
			return restClient.get()
				.uri(uri)
				.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
				.retrieve()
				.body(type);
		}
		catch (RestClientResponseException e) {
			// 예외 메시지·원인·응답 본문에는 키나 내부 정보가 들어갈 수 있어 연결하지 않는다.
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (HTTP " + e.getStatusCode().value() + ")");
		}
		catch (RestClientException e) {
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (" + e.getClass().getSimpleName() + ")");
		}
	}

	private static Coordinates coordinates(String x, String y) {
		if (isBlank(x) || isBlank(y)) {
			throw new IllegalArgumentException("좌표가 비어 있습니다");
		}
		try {
			return new Coordinates(Double.parseDouble(y.strip()), Double.parseDouble(x.strip()));
		}
		catch (NumberFormatException e) {
			throw new IllegalArgumentException("좌표 형식이 올바르지 않습니다");
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
