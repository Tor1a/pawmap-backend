package com.pawmap.place.infrastructure.mfds;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 식품안전나라 "반려동물 동반 음식점" 엑셀 목록을 내려받아 읽는다. 머리글이 달라지면 형식이 바뀐 것이므로 멈춘다.
 */
public class MfdsListClient {

	static final List<String> HEADERS = List.of("연번", "업소명", "업종", "지역", "업소주소");
	private static final Pattern BASE_DATE = Pattern.compile("\\((\\d{4})\\.(\\d{2})\\.(\\d{2})");
	private static final Pattern FILENAME = Pattern.compile("filename=\"([^\"]+)\"");

	private final RestClient restClient;
	private final URI listUri;

	public MfdsListClient(RestClient.Builder builder, MfdsProperties properties) {
		this.restClient = builder.build();
		this.listUri = URI.create(properties.listUrl());
	}

	public MfdsList fetch() {
		ResponseEntity<byte[]> response;
		try {
			response = restClient.post().uri(listUri).retrieve().toEntity(byte[].class);
		}
		catch (RestClientResponseException e) {
			throw new MfdsApiException("식약처 목록 다운로드 실패: HTTP " + e.getStatusCode().value());
		}
		catch (RestClientException e) {
			throw new MfdsApiException("식약처 목록 다운로드 실패: " + e.getClass().getSimpleName());
		}
		byte[] body = response.getBody();
		if (body == null || body.length == 0) {
			throw new MfdsApiException("식약처 목록 응답이 비어 있습니다");
		}
		return new MfdsList(readRows(body), baseDate(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)));
	}

	private List<MfdsListRow> readRows(byte[] body) {
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(body))) {
			Sheet sheet = workbook.getFirstSheet();
			List<Row> sheetRows = sheet.read();
			if (sheetRows.isEmpty() || !headerMatches(sheetRows.get(0))) {
				throw new MfdsApiException("식약처 목록 머리글이 예상과 다릅니다 (형식이 바뀌었을 수 있습니다)");
			}
			List<MfdsListRow> rows = new ArrayList<>();
			for (Row row : sheetRows.subList(1, sheetRows.size())) {
				String name = text(row, 1);
				String industry = text(row, 2);
				String address = text(row, 4);
				// 다섯 칸이 모두 빈 행만 건너뛴다. 하나라도 값이 있으면 검증에 넘겨 깨진 행(invalid)으로 세게 해,
				// 필수 칸만 빈 행 때문에 기존 업소가 목록에서 빠진 것으로 보이지 않게 한다.
				if (name == null && industry == null && address == null && text(row, 0) == null
						&& text(row, 3) == null) {
					continue;
				}
				rows.add(new MfdsListRow(name, industry, address));
			}
			if (rows.isEmpty()) {
				throw new MfdsApiException("식약처 목록에 데이터 행이 없습니다");
			}
			return rows;
		}
		catch (IOException | RuntimeException e) {
			if (e instanceof MfdsApiException api) {
				throw api;
			}
			throw new MfdsApiException("식약처 목록 엑셀을 읽지 못했습니다: " + e.getClass().getSimpleName());
		}
	}

	private static boolean headerMatches(Row row) {
		for (int i = 0; i < HEADERS.size(); i++) {
			if (!HEADERS.get(i).equals(text(row, i))) {
				return false;
			}
		}
		return true;
	}

	private static String text(Row row, int index) {
		if (index >= row.getCellCount()) {
			return null;
		}
		String value = row.getCellAsString(index).orElse(null);
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.strip();
	}

	private static Optional<LocalDate> baseDate(String contentDisposition) {
		if (contentDisposition == null) {
			return Optional.empty();
		}
		Matcher file = FILENAME.matcher(contentDisposition);
		if (!file.find()) {
			return Optional.empty();
		}
		String decoded;
		try {
			decoded = URLDecoder.decode(file.group(1), StandardCharsets.UTF_8);
		}
		catch (IllegalArgumentException e) {
			return Optional.empty();
		}
		Matcher date = BASE_DATE.matcher(decoded);
		if (!date.find()) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDate.of(Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)),
					Integer.parseInt(date.group(3))));
		}
		catch (DateTimeException e) {
			return Optional.empty();
		}
	}
}
