package com.pawmap.place.infrastructure.kto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KtoApiClientTest {

	private static final String BASE = "https://api.test";
	private static final String KEY = "secretKey%2B";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final KtoApiClient client = new KtoApiClient(builder, new KtoProperties(KEY, BASE));

	private static String items(int from, int count) {
		return IntStream.range(from, from + count)
				.mapToObj(i -> "{\"contentid\":\"" + i + "\",\"title\":\"t" + i + "\",\"addr1\":\"a\",\"addr2\":\"\","
						+ "\"mapx\":\"127.1\",\"mapy\":\"37.5\",\"modifiedtime\":\"20260316103559\","
						+ "\"lclsSystm1\":\"AC\",\"lclsSystm2\":\"AC03\",\"lclsSystm3\":\"AC030100\",\"firstimage\":\"x\"}")
				.collect(Collectors.joining(","));
	}

	private static String listBody(int total, int from, int count) {
		String items = count == 0 ? "\"\"" : "{\"item\":[" + items(from, count) + "]}";
		return "{\"response\":{\"header\":{\"resultCode\":\"0000\",\"resultMsg\":\"OK\"},\"body\":{\"items\":" + items
				+ ",\"numOfRows\":1000,\"pageNo\":1,\"totalCount\":" + total + "}}}";
	}

	@Test
	void fetchListReadsAllPages() {
		server.expect(queryParam("pageNo", "1")).andExpect(queryParam("numOfRows", "1000"))
				.andExpect(queryParam("MobileOS", "ETC")).andExpect(queryParam("MobileApp", "PawMap"))
				.andExpect(queryParam("_type", "json"))
				.andRespond(withSuccess(listBody(1500, 0, 1000), MediaType.APPLICATION_JSON));
		server.expect(queryParam("pageNo", "2")).andExpect(queryParam("numOfRows", "1000"))
				.andRespond(withSuccess(pagedBody(1500, 2, 1000, 500), MediaType.APPLICATION_JSON));

		List<KtoListItem> list = client.fetchList();

		assertThat(list).hasSize(1500);
		assertThat(list.get(0).title()).isEqualTo("t0");
		assertThat(list.get(0).lclsSystm2()).isEqualTo("AC03");
		assertThat(list.get(0).modifiedtime()).isEqualTo("20260316103559");
		server.verify();
	}

	@Test
	void fetchListThrowsWhenCollectedDiffersFromTotal() {
		server.expect(queryParam("pageNo", "1"))
				.andRespond(withSuccess(listBody(1500, 0, 1000), MediaType.APPLICATION_JSON));
		server.expect(queryParam("pageNo", "2"))
				.andRespond(withSuccess(listBody(1500, 0, 0), MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class);
	}

	private static String pagedBody(int total, int page, int from, int count) {
		return listBody(total, from, count).replace("\"pageNo\":1", "\"pageNo\":" + page);
	}

	@Test
	void repeatedPageWithMatchingTotalThrows() {
		server.expect(queryParam("pageNo", "1"))
				.andRespond(withSuccess(pagedBody(2000, 1, 0, 1000), MediaType.APPLICATION_JSON));
		server.expect(queryParam("pageNo", "2"))
				.andRespond(withSuccess(pagedBody(2000, 2, 0, 1000), MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class);
	}

	@Test
	void pageNoMismatchThrows() {
		server.expect(queryParam("pageNo", "1"))
				.andRespond(withSuccess(pagedBody(1500, 1, 0, 1000), MediaType.APPLICATION_JSON));
		server.expect(queryParam("pageNo", "2"))
				.andRespond(withSuccess(pagedBody(1500, 1, 1000, 500), MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class).hasMessageContaining("pageNo");
	}

	@Test
	void totalCountChangingBetweenPagesThrows() {
		server.expect(queryParam("pageNo", "1"))
				.andRespond(withSuccess(pagedBody(1500, 1, 0, 1000), MediaType.APPLICATION_JSON));
		server.expect(queryParam("pageNo", "2"))
				.andRespond(withSuccess(pagedBody(1000, 2, 0, 0), MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class).hasMessageContaining("totalCount");
	}

	@Test
	void detailForOtherContentIdReturnsEmpty() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":"
				+ "{\"item\":[{\"contentid\":\"999\",\"acmpyTypeCd\":\"전구역 동반가능\"}]},\"totalCount\":1}}}";
		server.expect(queryParam("contentId", "123")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThat(client.fetchDetail("123")).isEmpty();
	}

	@Test
	void fetchListHandlesSingleObjectItem() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":{\"item\":"
				+ "{\"contentid\":\"9\",\"title\":\"one\"}},\"totalCount\":1}}}";
		server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThat(client.fetchList()).singleElement().satisfies(i -> assertThat(i.contentid()).isEqualTo("9"));
	}

	@Test
	void fetchDetailReturnsItem() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"0000\",\"resultMsg\":\"OK\"},\"body\":{\"items\":"
				+ "{\"item\":[{\"contentid\":\"123\",\"acmpyTypeCd\":\"전구역 동반가능\",\"acmpyPsblCpam\":\"소형견\","
				+ "\"acmpyNeedMtr\":\"목줄\",\"etcAcmpyInfo\":\"기타\",\"relaAcdntRiskMtr\":\"주의\"}]},"
				+ "\"numOfRows\":10,\"pageNo\":1,\"totalCount\":1}}}";
		server.expect(queryParam("contentId", "123")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		Optional<KtoPetDetail> detail = client.fetchDetail("123");

		assertThat(detail).hasValueSatisfying(d -> {
			assertThat(d.acmpyTypeCd()).isEqualTo("전구역 동반가능");
			assertThat(d.acmpyPsblCpam()).isEqualTo("소형견");
		});
		server.verify();
	}

	@Test
	void fetchDetailEmptyItemsReturnsEmpty() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"0000\"},\"body\":{\"items\":\"\",\"totalCount\":0}}}";
		server.expect(queryParam("contentId", "123")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThat(client.fetchDetail("123")).isEmpty();
	}

	@Test
	void detailNoDataResultCodeReturnsEmpty() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"03\",\"resultMsg\":\"NODATA_ERROR\"}}}";
		server.expect(queryParam("contentId", "123")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThat(client.fetchDetail("123")).isEmpty();
	}

	@Test
	void detailHttp404ReturnsEmpty() {
		server.expect(queryParam("contentId", "123")).andRespond(withStatus(HttpStatus.NOT_FOUND));

		assertThat(client.fetchDetail("123")).isEmpty();
	}

	@Test
	void detailQuotaResultCodeThrows() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"22\",\"resultMsg\":\"LIMIT\"},\"body\":{}}}";
		server.expect(queryParam("contentId", "123")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client.fetchDetail("123")).isInstanceOf(KtoApiException.class);
	}

	@Test
	void listNoDataResultCodeStillThrows() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"03\"}}}";
		server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class);
	}

	@Test
	void resultCodeNotOkThrows() {
		String body = "{\"response\":{\"header\":{\"resultCode\":\"22\",\"resultMsg\":\"LIMIT\"},\"body\":{}}}";
		server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class).hasMessageNotContaining("secretKey");
	}

	@Test
	void quotaExceededXmlThrows() {
		String xml = "<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>22</returnReasonCode>"
				+ "</cmmMsgHeader></OpenAPI_ServiceResponse>";
		server.expect(queryParam("pageNo", "1")).andRespond(withSuccess(xml, MediaType.TEXT_XML));

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class)
				.hasMessageNotContaining("secretKey");
	}

	@Test
	void httpErrorThrowsWithoutKey() {
		server.expect(queryParam("pageNo", "1")).andRespond(withServerError());

		assertThatThrownBy(client::fetchList).isInstanceOf(KtoApiException.class)
				.hasMessageNotContaining("secretKey").hasNoCause();
	}
}
