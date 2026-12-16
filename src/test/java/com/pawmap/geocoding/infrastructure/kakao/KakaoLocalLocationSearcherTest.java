package com.pawmap.geocoding.infrastructure.kakao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import org.springframework.web.client.RestClient;

import com.pawmap.geocoding.application.LocationSearchFailedException;
import com.pawmap.geocoding.domain.Coordinates;
import com.pawmap.geocoding.domain.LocationCandidate;
import com.pawmap.geocoding.domain.NearbyPlace;
import com.pawmap.geocoding.domain.PlaceKind;
import com.pawmap.geocoding.domain.SearchKeyword;

class KakaoLocalLocationSearcherTest {

	private static final String BASE = "https://kakao.test";
	private static final String KEY = "secret-key-123";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	private KakaoLocalLocationSearcher searcher(String key) {
		return new KakaoLocalLocationSearcher(builder, new KakaoLocalProperties(key, BASE));
	}

	// MockRestRequestMatchers.queryParam은 디코딩하지 않으므로 직접 디코딩해 비교한다
	private static RequestMatcher queryParam(String name, String expected) {
		return request -> {
			List<String> values = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().get(name);
			assertThat(values).as("query param " + name).isNotNull()
				.singleElement()
				.satisfies(v -> assertThat(UriUtils.decode(v, StandardCharsets.UTF_8)).isEqualTo(expected));
		};
	}

	private static SearchKeyword keyword(String value) {
		return new SearchKeyword(value);
	}

	@Test
	void 주소_검색은_경로_query_size_헤더를_맞춰_보낸다() {
		server.expect(requestTo(startsWith(BASE + "/v2/local/search/address.json")))
			.andExpect(queryParam("query", "명동"))
			.andExpect(queryParam("size", "5"))
			.andExpect(header("Authorization", "KakaoAK " + KEY))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		searcher(KEY).searchRegions(keyword("명동"), 5);

		server.verify();
	}

	@Test
	void 키워드_검색은_size_10으로_보낸다() {
		server.expect(requestTo(startsWith(BASE + "/v2/local/search/keyword.json")))
			.andExpect(queryParam("query", "카페"))
			.andExpect(queryParam("size", "10"))
			.andExpect(header("Authorization", "KakaoAK " + KEY))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		searcher(KEY).searchPlaces(keyword("카페"), 10);

		server.verify();
	}

	@Test
	void 검색어를_인코딩해_보낸다() {
		server.expect(once(), request -> {
			assertThat(request.getURI().getRawQuery()).doesNotContain(" ", "#");
		})
			.andExpect(queryParam("query", "a&b #c"))
			.andExpect(request -> assertThat(request.getURI().getRawQuery().split("&")).hasSize(2))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		searcher(KEY).searchPlaces(keyword("a&b #c"), 10);

		server.verify();
	}

	@Test
	void 더하기_기호는_공백으로_해석되지_않게_인코딩한다() {
		server.expect(request -> assertThat(request.getURI().getRawQuery()).contains("query=a%2Bb"))
			.andExpect(queryParam("query", "a+b"))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		searcher(KEY).searchPlaces(keyword("a+b"), 10);

		server.verify();
	}

	@Test
	void 주소_결과를_REGION으로_바꾼다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[{"address_name":"서울 중구 명동","x":"126.9826","y":"37.5636"}]}
					""", MediaType.APPLICATION_JSON));

		List<LocationCandidate> result = searcher(KEY).searchRegions(keyword("명동"), 5);

		assertThat(result).containsExactly(
				LocationCandidate.region("서울 중구 명동", new Coordinates(37.5636, 126.9826)));
	}

	@Test
	void 키워드_결과는_도로명_주소를_우선한다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[
					 {"place_name":"A","road_address_name":"도로 1","address_name":"지번 1","x":"127.0","y":"37.0"},
					 {"place_name":"B","road_address_name":"","address_name":"지번 2","x":"127.1","y":"37.1"},
					 {"place_name":"C","road_address_name":"","address_name":"","x":"127.2","y":"37.2"}
					]}
					""", MediaType.APPLICATION_JSON));

		List<LocationCandidate> result = searcher(KEY).searchPlaces(keyword("가"), 10);

		assertThat(result).containsExactly(
				LocationCandidate.place("A", "도로 1", new Coordinates(37.0, 127.0)),
				LocationCandidate.place("B", "지번 2", new Coordinates(37.1, 127.1)),
				LocationCandidate.place("C", null, new Coordinates(37.2, 127.2)));
	}

	@Test
	void 좌표가_비었거나_잘못된_문서는_건너뛴다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[
					 {"place_name":"A","x":"","y":"37.0"},
					 {"place_name":"B","x":"127.0","y":"abc"},
					 {"place_name":"C","x":"127.0","y":"999"},
					 {"place_name":"D","address_name":"지번","x":"127.0","y":"37.0"}
					]}
					""", MediaType.APPLICATION_JSON));

		List<LocationCandidate> result = searcher(KEY).searchPlaces(keyword("가"), 10);

		assertThat(result).containsExactly(LocationCandidate.place("D", "지번", new Coordinates(37.0, 127.0)));
	}

	@Test
	void 서버_오류면_Failed이고_키를_노출하지_않는다() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withServerError());

		assertThatThrownBy(() -> searcher(KEY).searchPlaces(keyword("가"), 10))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasNoCause();
	}

	@Test
	void 인증_오류면_Failed이고_본문과_키를_노출하지_않는다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("leak-body-" + KEY));

		assertThatThrownBy(() -> searcher(KEY).searchRegions(keyword("가"), 5))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasMessageNotContaining("leak-body")
			.hasNoCause();
	}

	@Test
	void 연결_실패면_Failed() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withException(new IOException("connect " + KEY)));

		assertThatThrownBy(() -> searcher(KEY).searchPlaces(keyword("가"), 10))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasNoCause();
	}

	@Test
	void 본문이_없으면_장애로_본_Failed() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withSuccess());

		assertThatThrownBy(() -> searcher(KEY).searchPlaces(keyword("가"), 10))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void documents가_null이면_장애로_본_Failed() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":null}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searcher(KEY).searchRegions(keyword("가"), 5))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void documents가_빈_배열이면_빈_목록() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchRegions(keyword("가"), 5)).isNotNull().isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "[{}]", "[null]", "[{\"address_name\":\"명동\",\"x\":\"\",\"y\":\"37.0\"}]" })
	void 주소_documents가_있는데_하나도_변환하지_못하면_장애로_본_Failed(String documents) {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":" + documents + "}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searcher(KEY).searchRegions(keyword("가"), 5))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주소_documents에_올바른_문서와_깨진_문서가_섞이면_올바른_것만_돌려준다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[{}, null, {"address_name":"서울 중구 명동","x":"126.9826","y":"37.5636"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchRegions(keyword("가"), 5))
			.containsExactly(LocationCandidate.region("서울 중구 명동", new Coordinates(37.5636, 126.9826)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "[{}]", "[null]", "[{\"place_name\":\"A\",\"x\":\"127.0\",\"y\":\"abc\"}]" })
	void 키워드_documents가_있는데_하나도_변환하지_못하면_장애로_본_Failed(String documents) {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":" + documents + "}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searcher(KEY).searchPlaces(keyword("가"), 10))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 키워드_documents가_빈_배열이면_빈_목록() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchPlaces(keyword("가"), 10)).isNotNull().isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "[{}]", "[null]", "[{\"id\":\"abc\",\"place_name\":\"A\",\"x\":\"127.0\",\"y\":\"37.0\"}]" })
	void 주변_장소_documents가_있는데_하나도_변환하지_못하면_장애로_본_Failed(String documents) {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":" + documents + "}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주변_장소_검색은_좌표_반경_거리순_파라미터를_맞춰_보낸다() {
		server.expect(requestTo(startsWith(BASE + "/v2/local/search/keyword.json")))
			.andExpect(queryParam("query", "a&b 카페"))
			.andExpect(queryParam("x", "126.9873"))
			.andExpect(queryParam("y", "37.5633"))
			.andExpect(queryParam("radius", "200"))
			.andExpect(queryParam("sort", "distance"))
			.andExpect(queryParam("size", "15"))
			.andExpect(header("Authorization", "KakaoAK " + KEY))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		searcher(KEY).searchPlacesNear(keyword("a&b 카페"), new Coordinates(37.5633, 126.9873), 200, 15);

		server.verify();
	}

	@Test
	void 주변_장소_결과를_순서대로_id와_함께_바꾼다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[
					 {"id":"111","place_name":"가까운 카페","x":"127.0","y":"37.0"},
					 {"id":"222","place_name":"먼 카페","x":"127.1","y":"37.1"}
					]}
					""", MediaType.APPLICATION_JSON));

		List<NearbyPlace> result = searcher(KEY).searchPlacesNear(keyword("카페"), new Coordinates(37.0, 127.0), 200,
				15);

		assertThat(result).containsExactly(new NearbyPlace("111", "가까운 카페", new Coordinates(37.0, 127.0)),
				new NearbyPlace("222", "먼 카페", new Coordinates(37.1, 127.1)));
	}

	@Test
	void 주변_장소에서_id_이름_좌표가_잘못된_문서는_건너뛴다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[
					 null,
					 {"place_name":"id없음","x":"127.0","y":"37.0"},
					 {"id":"abc","place_name":"숫자아님","x":"127.0","y":"37.0"},
					 {"id":"1","place_name":"","x":"127.0","y":"37.0"},
					 {"id":"2","place_name":"좌표없음","x":"","y":"37.0"},
					 {"id":"3","place_name":"좌표범위","x":"127.0","y":"999"},
					 {"id":"4","place_name":"정상","x":"127.0","y":"37.0"}
					]}
					""", MediaType.APPLICATION_JSON));

		List<NearbyPlace> result = searcher(KEY).searchPlacesNear(keyword("가"), new Coordinates(37.0, 127.0), 200,
				15);

		assertThat(result).containsExactly(new NearbyPlace("4", "정상", new Coordinates(37.0, 127.0)));
	}

	@Test
	void 주변_장소_검색이_실패하면_Failed이고_본문과_키를_노출하지_않는다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withStatus(HttpStatus.BAD_REQUEST).body("leak-body-" + KEY));

		assertThatThrownBy(
				() -> searcher(KEY).searchPlacesNear(keyword("가"), new Coordinates(37.0, 127.0), 200, 15))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasMessageNotContaining("leak-body")
			.hasNoCause();
	}

	@Test
	void 주변_장소_연결_실패면_Failed() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withException(new IOException("connect " + KEY)));

		assertThatThrownBy(
				() -> searcher(KEY).searchPlacesNear(keyword("가"), new Coordinates(37.0, 127.0), 200, 15))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasNoCause();
	}

	@Test
	void 주변_장소_본문이_없으면_장애로_본_Failed이고_키를_노출하지_않는다() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withSuccess());

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasNoCause()
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주변_장소_본문이_빈_객체면_장애로_본_Failed() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주변_장소_documents가_null이면_장애로_본_Failed() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":null}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주변_장소_documents가_빈_배열이면_빈_목록() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":[]}", MediaType.APPLICATION_JSON));

		assertThat(searchNear(searcher(KEY))).isNotNull().isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = { 500, 502, 503, 401, 403, 429 })
	void 주변_장소_서버오류_인증오류_할당량초과는_장애다(int status) {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withStatus(HttpStatus.valueOf(status)).body("leak-body-" + KEY));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasMessageNotContaining("leak-body")
			.hasNoCause()
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@ParameterizedTest
	@ValueSource(ints = { 400, 404 })
	void 주변_장소_그_밖의_4xx는_장애가_아니다(int status) {
		server.expect(requestTo(startsWith(BASE))).andRespond(withStatus(HttpStatus.valueOf(status)));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isFalse());
	}

	@Test
	void 주변_장소_연결_실패는_장애다() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withException(new IOException("connect " + KEY)));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	@Test
	void 주변_장소_응답_형식이_깨졌으면_장애다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{not json " + KEY, MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> searchNear(searcher(KEY)))
			.isInstanceOf(LocationSearchFailedException.class)
			.hasMessageNotContaining(KEY)
			.hasNoCause()
			.satisfies(e -> assertThat(((LocationSearchFailedException) e).serviceUnavailable()).isTrue());
	}

	private static List<NearbyPlace> searchNear(KakaoLocalLocationSearcher s) {
		return s.searchPlacesNear(keyword("가"), new Coordinates(37.0, 127.0), 200, 15);
	}

	@Test
	void 주변_장소_반경과_개수는_카카오_허용_범위여야_한다() {
		KakaoLocalLocationSearcher s = searcher(KEY);
		Coordinates center = new Coordinates(37.0, 127.0);

		assertThatThrownBy(() -> s.searchPlacesNear(keyword("가"), center, -1, 15))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> s.searchPlacesNear(keyword("가"), center, 20001, 15))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> s.searchPlacesNear(keyword("가"), center, 200, 0))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> s.searchPlacesNear(keyword("가"), center, 200, 16))
			.isInstanceOf(IllegalArgumentException.class);
		server.verify();
	}

	@Test
	void 키가_공백이거나_없으면_사용할_수_없다() {
		assertThat(searcher("  ").isAvailable()).isFalse();
		assertThat(searcher("").isAvailable()).isFalse();
		assertThat(searcher(null).isAvailable()).isFalse();
		assertThat(searcher(KEY).isAvailable()).isTrue();
	}


	@Test
	void 키워드_결과는_카테고리로_종류를_정하고_가게도_거르지_않고_돌려준다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[
					 {"place_name":"가나카페 본점","category_group_code":"CE7",
					  "category_name":"음식점 > 카페 > 커피전문점 > 가나카페","x":"127.0","y":"37.0"},
					 {"place_name":"다라역","category_group_code":"",
					  "category_name":"교통,수송 > 기차,철도 > 기차역 > KTX정차역","x":"127.1","y":"37.1"},
					 {"place_name":"다라역 1호선","category_group_code":"SW8",
					  "category_name":"교통,수송 > 지하철,전철 > 수도권1호선","x":"127.2","y":"37.2"}
					]}
					""", MediaType.APPLICATION_JSON));

		List<LocationCandidate> result = searcher(KEY).searchPlaces(keyword("다라역"), 15);

		assertThat(result).extracting(LocationCandidate::name, LocationCandidate::placeKind)
			.containsExactly(tuple("가나카페 본점", PlaceKind.STORE),
					tuple("다라역", PlaceKind.STATION),
					tuple("다라역 1호선", PlaceKind.STATION));
	}

	@Test
	void 가게만_있는_응답도_변환_실패가_아니다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[{"place_name":"카페","category_group_code":"CE7",
					 "category_name":"음식점 > 카페","x":"127.0","y":"37.0"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchPlaces(keyword("카페"), 15)).hasSize(1);
	}

	@Test
	void 주변_장소_검색은_가게도_거르지_않는다() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("""
					{"documents":[{"id":"1","place_name":"가나카페","category_group_code":"CE7",
					 "category_name":"음식점 > 카페","x":"127.0","y":"37.0"}]}
					""", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchPlacesNear(keyword("가나카페"), new Coordinates(37.0, 127.0), 200, 15))
			.containsExactly(new NearbyPlace("1", "가나카페", new Coordinates(37.0, 127.0)));
	}
}
