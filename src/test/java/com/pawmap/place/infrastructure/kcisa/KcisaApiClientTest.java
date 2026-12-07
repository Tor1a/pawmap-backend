package com.pawmap.place.infrastructure.kcisa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KcisaApiClientTest {

	private static final String BASE = "https://api.test";
	private static final String PATH = "/api/x";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	private KcisaApiClient client(String key) {
		return new KcisaApiClient(builder, new KcisaProperties(key, BASE, PATH, 2));
	}

	private static String row(String name) {
		return "{\"시설명\":\"" + name + "\"}";
	}

	private static String page(int page, int total, int current, String... names) {
		String data = String.join(",", java.util.Arrays.stream(names).map(KcisaApiClientTest::row).toList());
		return "{\"page\":" + page + ",\"perPage\":2,\"totalCount\":" + total + ",\"currentCount\":" + current
				+ ",\"matchCount\":" + total + ",\"data\":[" + data + "]}";
	}

	@Test
	void 모든_페이지를_모은다() {
		server.expect(requestTo(BASE + PATH + "?page=1&perPage=2&serviceKey=k"))
				.andRespond(withSuccess(page(1, 3, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE + PATH + "?page=2&perPage=2&serviceKey=k"))
				.andRespond(withSuccess(page(2, 3, 1, "c"), MediaType.APPLICATION_JSON));

		List<KcisaFacilityRow> rows = client("k").fetchAll();

		assertThat(rows).extracting(KcisaFacilityRow::name).containsExactly("a", "b", "c");
		server.verify();
	}

	@Test
	void 인증키를_다시_인코딩하지_않는다() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("serviceKey=ab%2Bc%3D%3D")))
				.andRespond(withSuccess(page(1, 1, 1, "a"), MediaType.APPLICATION_JSON));

		client("ab%2Bc%3D%3D").fetchAll();

		server.verify();
	}

	@Test
	void data가_없는_응답이면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess("{\"code\":0,\"msg\":\"정상\"}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class);
	}

	@Test
	void 중간_페이지가_짧으면_합계가_맞아도_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 1, "a"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 3, "b", "c", "d"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("페이지 행 수");
	}

	@Test
	void 마지막_페이지가_넘치면_합계가_맞아도_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 3, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 3, 2, "c", "d"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("페이지 행 수");
	}

	@Test
	void 페이지_건수가_맞지_않으면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 3, 2, "a"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class);
	}

	@Test
	void 모은_행_수가_totalCount와_다르면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 5, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 5, 0), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class);
	}

	@Test
	void 요청한_페이지가_아닌_응답이면_행_수가_맞아도_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(1, 4, 2, "c", "d"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("page");
	}

	@Test
	void 페이지_본문이_앞_페이지와_같으면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("본문이 앞 페이지와 같습니다");
	}

	@Test
	void 페이지_본문이_순서만_달라도_앞_페이지와_같으면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 2, "b", "a"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("본문이 앞 페이지와 같습니다");
	}

	@Test
	void 행_구성이_다르면_같은_행이_반복돼도_정상이다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 2, "a", "a"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));

		assertThat(client("k").fetchAll()).extracting(KcisaFacilityRow::name).containsExactly("a", "a", "a", "b");
	}

	@Test
	void 페이지끼리_행_하나만_겹치면_정상이다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 4, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 2, "b", "c"), MediaType.APPLICATION_JSON));

		assertThat(client("k").fetchAll()).extracting(KcisaFacilityRow::name).containsExactly("a", "b", "b", "c");
	}

	@Test
	void 페이지마다_totalCount가_바뀌면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(page(1, 3, 2, "a", "b"), MediaType.APPLICATION_JSON));
		server.expect(queryParam("page", "2"))
				.andRespond(withSuccess(page(2, 4, 2, "c", "d"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.hasMessageContaining("totalCount");
	}

	@Test
	void page_필드가_없으면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(
						"{\"perPage\":2,\"totalCount\":1,\"currentCount\":1,\"data\":[" + row("a") + "]}",
						MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class);
	}

	@Test
	void perPage가_요청과_다르면_실패한다() {
		server.expect(queryParam("page", "1"))
				.andRespond(withSuccess(
						"{\"page\":1,\"perPage\":10,\"totalCount\":1,\"currentCount\":1,\"data\":[" + row("a") + "]}",
						MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client("k").fetchAll()).isInstanceOf(KcisaApiException.class);
	}

	@Test
	void HTTP_오류면_실패하고_키를_노출하지_않는다() {
		server.expect(queryParam("page", "1")).andRespond(withServerError());

		assertThatThrownBy(() -> client("SECRETKEY%2B").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.satisfies(e -> {
					assertThat(e.getMessage()).doesNotContain("SECRETKEY");
					Throwable cause = e.getCause();
					while (cause != null) {
						assertThat(String.valueOf(cause.getMessage())).doesNotContain("SECRETKEY");
						cause = cause.getCause();
					}
				});
	}

	@Test
	void IO_오류여도_키를_노출하지_않는다() {
		server.expect(queryParam("page", "1")).andRespond(withException(new IOException("connect failed SECRETKEY%2B")));

		assertThatThrownBy(() -> client("SECRETKEY%2B").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.satisfies(e -> {
					assertThat(e.getCause()).isNull();
					assertThat(e.getMessage()).doesNotContain("SECRETKEY");
				});
	}

	@Test
	void 인코딩되지_않은_키면_키를_노출하지_않고_실패한다() {
		assertThatThrownBy(() -> client("ab==").fetchAll())
				.isInstanceOf(KcisaApiException.class)
				.satisfies(e -> {
					assertThat(e.getCause()).isNull();
					assertThat(e.getMessage()).doesNotContain("ab==");
				});
	}
}
