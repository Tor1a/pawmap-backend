package com.pawmap.geocoding.infrastructure.kakao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
	void 본문이_없으면_빈_목록() {
		server.expect(requestTo(startsWith(BASE))).andRespond(withSuccess());

		assertThat(searcher(KEY).searchPlaces(keyword("가"), 10)).isNotNull().isEmpty();
	}

	@Test
	void documents가_null이면_빈_목록() {
		server.expect(requestTo(startsWith(BASE)))
			.andRespond(withSuccess("{\"documents\":null}", MediaType.APPLICATION_JSON));

		assertThat(searcher(KEY).searchRegions(keyword("가"), 5)).isNotNull().isEmpty();
	}

	@Test
	void 키가_공백이거나_없으면_사용할_수_없다() {
		assertThat(searcher("  ").isAvailable()).isFalse();
		assertThat(searcher("").isAvailable()).isFalse();
		assertThat(searcher(null).isAvailable()).isFalse();
		assertThat(searcher(KEY).isAvailable()).isTrue();
	}

}
