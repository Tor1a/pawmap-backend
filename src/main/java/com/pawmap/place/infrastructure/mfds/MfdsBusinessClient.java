package com.pawmap.place.infrastructure.mfds;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식품안전나라 I1200(인허가 업소) 조회. 인증키가 URL 경로에 들어가므로 예외 메시지에 URL·키를 넣지 않는다.
 * 오류도 HTTP 200 본문의 RESULT.CODE로 오므로 본문을 문자열로 받아 코드를 먼저 확인한다.
 */
public class MfdsBusinessClient {

	static final int PAGE_SIZE = 100;
	private static final String OK = "INFO-000";
	private static final String NO_DATA = "INFO-200";
	/** 인증·활용신청·한도·권한·서비스 오류: 계속해도 모두 실패하므로 작업 전체를 멈춘다. */
	private static final Set<String> ABORT_CODES = Set.of("INFO-100", "INFO-110", "INFO-120", "INFO-300", "INFO-310",
			"INFO-320", "INFO-400", "INFO-600", "ERROR-310", "ERROR-500", "ERROR-503", "ERROR-601");

	private final RestClient restClient;
	private final MfdsProperties properties;
	private final JsonMapper mapper = JsonMapper.builder().build();

	public MfdsBusinessClient(RestClient.Builder builder, MfdsProperties properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	public MfdsLookup lookup(String name) {
		URI uri;
		try {
			// 인코딩을 직접 했으므로 URI.create가 다시 인코딩하지 않는다.
			uri = URI.create(properties.baseUrl() + "/" + properties.apiKey() + "/I1200/json/1/" + PAGE_SIZE
					+ "/BSSH_NM=" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8));
		}
		catch (IllegalArgumentException e) {
			// 예외 메시지에 잘못된 키 값이 그대로 인용될 수 있어 원인을 연결하지 않는다.
			throw new MfdsApiException("식약처 인증키 형식이 올바르지 않습니다");
		}
		String text;
		try {
			text = restClient.get().uri(uri).retrieve().body(String.class);
		}
		catch (RestClientResponseException e) {
			int status = e.getStatusCode().value();
			if (status == 401 || status == 403 || status == 429) {
				throw new MfdsApiException("식약처 호출 거부: HTTP " + status);
			}
			throw new MfdsLookupException("식약처 조회 실패: HTTP " + status);
		}
		catch (RestClientException e) {
			throw new MfdsLookupException("식약처 조회 실패: " + e.getClass().getSimpleName());
		}
		if (text == null || text.isBlank()) {
			throw new MfdsLookupException("식약처 응답이 비어 있습니다");
		}
		JsonNode service;
		try {
			service = mapper.readTree(text).path("I1200");
		}
		catch (JacksonException e) {
			throw new MfdsLookupException("식약처 응답을 JSON으로 읽지 못했습니다");
		}
		String code = service.path("RESULT").path("CODE").asString("");
		if (NO_DATA.equals(code)) {
			return new MfdsLookup(0, List.of());
		}
		if (ABORT_CODES.contains(code)) {
			throw new MfdsApiException("식약처 결과 코드: " + code);
		}
		if (!OK.equals(code)) {
			throw new MfdsLookupException("식약처 결과 코드가 정상이 아닙니다: " + (code.isEmpty() ? "(없음)" : code));
		}
		return parse(service);
	}

	private MfdsLookup parse(JsonNode service) {
		try {
			int total = service.path("total_count").asInt(-1);
			JsonNode rowNode = service.path("row");
			List<MfdsBusiness> rows = new ArrayList<>();
			if (rowNode.isArray()) {
				for (JsonNode node : rowNode) {
					if (!node.isObject()) {
						throw new MfdsLookupException("식약처 응답에 형식이 깨진 행이 있습니다");
					}
					rows.add(mapper.treeToValue(node, MfdsBusiness.class));
				}
			}
			if (total < 0) {
				throw new MfdsLookupException("식약처 응답에 total_count가 없습니다");
			}
			if (rows.size() != Math.min(total, PAGE_SIZE)) {
				throw new MfdsLookupException("식약처 응답 행 수가 total_count와 다릅니다");
			}
			return new MfdsLookup(total, rows);
		}
		catch (JacksonException e) {
			throw new MfdsLookupException("식약처 응답 항목을 읽지 못했습니다");
		}
	}

	public record MfdsLookup(int totalCount, List<MfdsBusiness> rows) {
	}
}
