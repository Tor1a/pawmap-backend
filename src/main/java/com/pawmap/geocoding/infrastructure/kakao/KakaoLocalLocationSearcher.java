package com.pawmap.geocoding.infrastructure.kakao;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.application.LocationSearcher;
import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.NearbyPlace;
import com.pawmap.geocoding.domain.SearchKeyword;

/**
 * 카카오 로컬 REST API(주소 검색, 키워드 검색)로 위치 후보를 찾는다.
 */
public class KakaoLocalLocationSearcher implements LocationSearcher {

	private static final String ADDRESS_PATH = "/v2/local/search/address.json";
	private static final String KEYWORD_PATH = "/v2/local/search/keyword.json";
	// 카카오 키워드 검색 허용 범위
	private static final int MAX_RADIUS_METERS = 20000;
	private static final int MAX_KEYWORD_SIZE = 15;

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
		return parseDocuments("주소", documents("주소", body, KakaoAddressResponse::documents),
				document -> LocationCandidate.region(document.addressName(),
						coordinates(document.x(), document.y())));
	}

	@Override
	public List<LocationCandidate> searchPlaces(SearchKeyword keyword, int size) {
		KakaoKeywordResponse body = call("키워드", KEYWORD_PATH, keyword, size, KakaoKeywordResponse.class);
		return parseDocuments("키워드", documents("키워드", body, KakaoKeywordResponse::documents), document -> {
			String address = isBlank(document.roadAddressName()) ? document.addressName()
					: document.roadAddressName();
			return LocationCandidate.place(document.placeName(), address, coordinates(document.x(), document.y()),
					KakaoPlaceKindClassifier.classify(document.categoryGroupCode(), document.categoryName()));
		});
	}

	@Override
	public List<NearbyPlace> searchPlacesNear(SearchKeyword keyword, Coordinates center, int radiusMeters, int size) {
		if (radiusMeters < 0 || radiusMeters > MAX_RADIUS_METERS) {
			throw new IllegalArgumentException("반경은 0 ~ " + MAX_RADIUS_METERS + "m 범위여야 합니다: " + radiusMeters);
		}
		if (size < 1 || size > MAX_KEYWORD_SIZE) {
			throw new IllegalArgumentException("개수는 1 ~ " + MAX_KEYWORD_SIZE + " 범위여야 합니다: " + size);
		}
		Map<String, Object> params = new LinkedHashMap<>();
		params.put("x", center.lng());
		params.put("y", center.lat());
		params.put("radius", radiusMeters);
		params.put("sort", "distance");
		KakaoKeywordResponse body = call("주변 장소", KEYWORD_PATH, keyword, size, params, KakaoKeywordResponse.class);
		// 카카오가 거리순으로 준 순서를 그대로 유지한다.
		return parseDocuments("주변 장소", documents("주변 장소", body, KakaoKeywordResponse::documents),
				document -> new NearbyPlace(document.id(), document.placeName(),
						coordinates(document.x(), document.y())));
	}

	private <T> T call(String kind, String path, SearchKeyword keyword, int size, Class<T> type) {
		return call(kind, path, keyword, size, Map.of(), type);
	}

	private <T> T call(String kind, String path, SearchKeyword keyword, int size, Map<String, Object> extraParams,
			Class<T> type) {
		// 검색어는 URI 변수로 넣어 예약 문자(&, +, #, 공백)까지 모두 퍼센트 인코딩한다.
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(properties.baseUrl() + path)
			.queryParam("query", "{query}")
			.queryParam("size", size);
		extraParams.forEach(builder::queryParam);
		URI uri = builder.encode().build(Map.of("query", keyword.value()));
		try {
			return restClient.get()
				.uri(uri)
				.header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
				.retrieve()
				.body(type);
		}
		catch (RestClientResponseException e) {
			// 예외 메시지·원인·응답 본문에는 키나 내부 정보가 들어갈 수 있어 연결하지 않는다.
			int status = e.getStatusCode().value();
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (HTTP " + status + ")",
					isServiceUnavailable(status));
		}
		catch (RestClientException e) {
			// 연결·시간 초과, 응답 형식 오류 등: 요청이 아니라 서비스 쪽 문제로 본다.
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (" + e.getClass().getSimpleName() + ")",
					true);
		}
	}

	/**
	 * 5xx, 인증 오류(401·403: 키 문제), 할당량 초과(429)는 어떤 검색어로 불러도 실패하므로 장애로 본다. 그 밖의 4xx 는 이 요청만의
	 * 실패다.
	 */
	private static boolean isServiceUnavailable(int status) {
		return status >= 500 || status == 401 || status == 403 || status == 429;
	}

	/**
	 * 본문이나 {@code documents} 가 없으면(빈 본문, {@code {}}) 정상 응답이 아니므로 장애로 본다. {@code documents: []} 만 결과 0건이다.
	 */
	private static <B, D> List<D> documents(String kind, B body, Function<B, List<D>> documents) {
		List<D> result = body == null ? null : documents.apply(body);
		if (result == null) {
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (응답에 documents 없음)", true);
		}
		return result;
	}

	/**
	 * 문서를 순서대로 변환한다. ID·좌표·이름이 올바르지 않은 문서(null 포함)는 건너뛴다. 단 문서가 있는데 하나도 변환하지 못하면
	 * 응답 형식이 바뀌었거나 깨진 것이므로 결과 0건이 아니라 장애로 본다({@code documents: []} 만 결과 0건).
	 */
	private static <D, R> List<R> parseDocuments(String kind, List<D> documents, Function<D, R> parser) {
		List<R> result = new ArrayList<>();
		for (D document : documents) {
			if (document == null) {
				continue;
			}
			try {
				result.add(parser.apply(document));
			}
			catch (IllegalArgumentException | NullPointerException e) {
				// 이 문서만 건너뛴다.
			}
		}
		if (!documents.isEmpty() && result.isEmpty()) {
			throw new LocationSearchFailedException("카카오 " + kind + " 검색 실패 (모든 documents 형식 오류)", true);
		}
		return result;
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
