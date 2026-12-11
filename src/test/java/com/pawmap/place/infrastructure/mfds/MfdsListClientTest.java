package com.pawmap.place.infrastructure.mfds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MfdsListClientTest {

	private static final String LIST_URL = "https://list.test/downloadExcel.do";
	private static final String DISPOSITION = "attachment; filename=\"%EB%B0%98%EB%A0%A4%EB%8F%99%EB%AC%BC_%EB%8F%99%EB%B0%98%EA%B0%80%EB%8A%A5_%EC%97%85%EC%86%8C%ED%98%84%ED%99%A9%282026.12.10+18%EC%8B%9C06%EB%B6%84+%EA%B8%B0%EC%A4%80%29.xlsx\"";

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final MfdsListClient client = new MfdsListClient(builder,
			new MfdsProperties("testkey", "https://api.test/api", LIST_URL, Duration.ofMinutes(40), 90));

	private static byte[] xlsx(List<List<String>> rows) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (Workbook workbook = new Workbook(out, "test", "1.0")) {
			Worksheet sheet = workbook.newWorksheet("목록");
			for (int r = 0; r < rows.size(); r++) {
				for (int c = 0; c < rows.get(r).size(); c++) {
					sheet.value(r, c, rows.get(r).get(c));
				}
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private static final List<String> HEADER = List.of("연번", "업소명", "업종", "지역", "업소주소");

	@Test
	void readsRowsAndBaseDate() {
		byte[] body = xlsx(List.of(HEADER, List.of("1", "멍멍식당", "일반음식점", "서울", "서울 강남구 1"),
				List.of("2", "냥카페", "휴게음식점", "부산", "부산 중구 2")));
		HttpHeaders headers = new HttpHeaders();
		headers.add(HttpHeaders.CONTENT_DISPOSITION, DISPOSITION);
		server.expect(requestTo(LIST_URL)).andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess(body, MediaType.APPLICATION_OCTET_STREAM).headers(headers));

		MfdsList list = client.fetch();

		assertThat(list.rows()).containsExactly(new MfdsListRow("멍멍식당", "일반음식점", "서울 강남구 1"),
				new MfdsListRow("냥카페", "휴게음식점", "부산 중구 2"));
		assertThat(list.baseDate()).contains(LocalDate.of(2026, 12, 10));
		server.verify();
	}

	@Test
	void rowWithOnlySerialOrRegionIsKeptForValidationButFullyBlankRowIsSkipped() {
		byte[] body = xlsx(List.of(HEADER, List.of("1", "멍멍식당", "일반음식점", "서울", "서울 강남구 1"),
				List.of("2", " ", "", "부산", ""), List.of(" ", "", "", "", "")));
		server.expect(requestTo(LIST_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_OCTET_STREAM));

		MfdsList list = client.fetch();

		assertThat(list.rows()).containsExactly(new MfdsListRow("멍멍식당", "일반음식점", "서울 강남구 1"),
				new MfdsListRow(null, null, null));
	}

	@Test
	void missingFilenameDateIsEmpty() {
		byte[] body = xlsx(List.of(HEADER, List.of("1", "멍멍식당", "일반음식점", "서울", "서울 강남구 1")));
		server.expect(requestTo(LIST_URL))
				.andRespond(withSuccess(body, MediaType.APPLICATION_OCTET_STREAM));

		MfdsList list = client.fetch();

		assertThat(list.baseDate()).isEmpty();
		assertThat(list.rows()).hasSize(1);
	}

	@Test
	void wrongHeaderThrows() {
		byte[] body = xlsx(List.of(List.of("연번", "이름", "업종", "지역", "업소주소"),
				List.of("1", "멍멍식당", "일반음식점", "서울", "서울 강남구 1")));
		server.expect(requestTo(LIST_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_OCTET_STREAM));

		assertThatThrownBy(client::fetch).isInstanceOf(MfdsApiException.class);
	}

	@Test
	void noDataRowsThrows() {
		server.expect(requestTo(LIST_URL))
				.andRespond(withSuccess(xlsx(List.of(HEADER)), MediaType.APPLICATION_OCTET_STREAM));

		assertThatThrownBy(client::fetch).isInstanceOf(MfdsApiException.class);
	}

	@Test
	void notAnExcelFileThrows() {
		server.expect(requestTo(LIST_URL)).andRespond(withSuccess("<html>error</html>", MediaType.TEXT_HTML));

		assertThatThrownBy(client::fetch).isInstanceOf(MfdsApiException.class);
	}
}
