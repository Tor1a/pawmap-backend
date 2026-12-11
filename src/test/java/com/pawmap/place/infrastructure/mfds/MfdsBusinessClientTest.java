package com.pawmap.place.infrastructure.mfds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;

class MfdsBusinessClientTest {

	private static final String BASE = "https://api.test/api";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final MfdsBusinessClient client = new MfdsBusinessClient(builder,
			new MfdsProperties("testkey", BASE, "https://list.test", Duration.ofMinutes(40), 90));

	private static String row(String no) {
		return "{\"LCNS_NO\":\"" + no + "\",\"BSSH_NM\":\"카페 A&B\",\"INDUTY_NM\":\"휴게음식점\","
				+ "\"LOCP_ADDR\":\"서울 강남구 1\",\"SITE_X\":\"127.1\",\"SITE_Y\":\"37.5\",\"PET_OUTIN_YN\":\"Y\","
				+ "\"CLSBIZ_DT\":\"\",\"LAST_UPDT_DTM\":\"2026-01-01 00:00:00.0\",\"UNKNOWN_FIELD\":\"x\"}";
	}

	private static String code(String code) {
		return "{\"I1200\":{\"total_count\":\"0\",\"RESULT\":{\"MSG\":\"m\",\"CODE\":\"" + code + "\"}}}";
	}

	private void respond(String body) {
		server.expect(org.springframework.test.web.client.ExpectedCount.once(),
				org.springframework.test.web.client.match.MockRestRequestMatchers.anything())
				.andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
	}

	@Test
	void lookupBuildsPathWithEncodedName() {
		String encoded = UriUtils.encodePathSegment("카페 A&B", StandardCharsets.UTF_8);
		server.expect(requestTo(BASE + "/testkey/I1200/json/1/100/BSSH_NM=" + encoded))
				.andRespond(withSuccess("{\"I1200\":{\"total_count\":\"2\",\"RESULT\":{\"MSG\":\"정상처리되었습니다.\","
						+ "\"CODE\":\"INFO-000\"},\"row\":[" + row("1") + "," + row("2") + "]}}", MediaType.APPLICATION_JSON));

		MfdsBusinessClient.MfdsLookup lookup = client.lookup("카페 A&B");

		assertThat(lookup.totalCount()).isEqualTo(2);
		assertThat(lookup.rows()).hasSize(2);
		assertThat(lookup.rows().get(0).licenseNo()).isEqualTo("1");
		assertThat(lookup.rows().get(0).siteX()).isEqualTo("127.1");
		assertThat(lookup.rows().get(0).petOutinYn()).isEqualTo("Y");
		server.verify();
	}

	@Test
	void noDataReturnsEmpty() {
		respond(code("INFO-200"));

		MfdsBusinessClient.MfdsLookup lookup = client.lookup("없는집");

		assertThat(lookup.totalCount()).isZero();
		assertThat(lookup.rows()).isEmpty();
	}

	@Test
	void quotaCodeThrowsApiException() {
		respond(code("INFO-300"));

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsApiException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void notRegisteredThrowsApiException() {
		respond(code("INFO-110"));

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsApiException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void otherErrorCodeThrowsLookupException() {
		respond(code("ERROR-332"));

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsLookupException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void unparsableBodyThrowsLookupException() {
		respond("<html>oops</html>");

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsLookupException.class);
	}

	@Test
	void http500ThrowsLookupException() {
		server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.anything())
				.andRespond(withServerError());

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsLookupException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void http429ThrowsApiException() {
		server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.anything())
				.andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsApiException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void rowCountDifferentFromTotalCountThrowsLookupException() {
		respond("{\"I1200\":{\"total_count\":\"2\",\"RESULT\":{\"MSG\":\"정상처리되었습니다.\","
				+ "\"CODE\":\"INFO-000\"},\"row\":[" + row("1") + "]}}");

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsLookupException.class)
				.hasMessageNotContaining("testkey");
	}

	@Test
	void nonObjectRowThrowsLookupException() {
		respond("{\"I1200\":{\"total_count\":\"1\",\"RESULT\":{\"MSG\":\"정상처리되었습니다.\","
				+ "\"CODE\":\"INFO-000\"},\"row\":[null]}}");

		assertThatThrownBy(() -> client.lookup("a")).isInstanceOf(MfdsLookupException.class)
				.hasMessageNotContaining("testkey");
	}
}
