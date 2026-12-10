package com.pawmap.place.infrastructure.kto;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * KorPetTourService2의 목록(areaBasedList2)과 상세(detailPetTour2)를 가져온다.
 * 한도 초과·인증 오류는 HTTP 200에 XML로 오므로 본문을 문자열로 받아 먼저 확인한다.
 */
public class KtoApiClient {

	static final int PAGE_SIZE = 1000;
	private static final String OK = "0000";
	private static final String NO_DATA = "03";

	private final RestClient restClient;
	private final KtoProperties properties;
	private final JsonMapper mapper = JsonMapper.builder().build();

	public KtoApiClient(RestClient.Builder builder, KtoProperties properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	public List<KtoListItem> fetchList() {
		List<KtoListItem> all = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		Integer firstTotal = null;
		int page = 1;
		while (true) {
			JsonNode body = call("/areaBasedList2", "numOfRows=" + PAGE_SIZE + "&pageNo=" + page, "page=" + page, false);
			JsonNode totalNode = body.path("totalCount");
			if (!totalNode.isNumber() && !totalNode.isString()) {
				throw new KtoApiException("KTO 응답에 totalCount가 없습니다 (page=" + page + ")");
			}
			int total = totalNode.asInt(-1);
			if (firstTotal == null) {
				firstTotal = total;
			}
			else if (firstTotal != total) {
				throw new KtoApiException("KTO totalCount가 페이지마다 다릅니다: 처음=" + firstTotal + ", page " + page + "=" + total);
			}
			JsonNode pageNode = body.path("pageNo");
			if (!pageNode.isMissingNode() && !pageNode.isNull() && pageNode.asInt(-1) != page) {
				throw new KtoApiException("KTO 응답의 pageNo가 요청과 다릅니다: 요청=" + page + ", 응답=" + pageNode.asString(""));
			}
			List<KtoListItem> items = items(body, KtoListItem.class);
			for (KtoListItem item : items) {
				if (item.contentid() != null && !ids.add(item.contentid())) {
					throw new KtoApiException("KTO 목록에 같은 contentid가 중복됩니다: " + item.contentid() + " (page=" + page + ")");
				}
			}
			all.addAll(items);
			if (all.size() >= total || items.isEmpty()) {
				if (all.size() != total) {
					throw new KtoApiException("모은 건수(" + all.size() + ")가 totalCount(" + total + ")와 다릅니다");
				}
				return all;
			}
			page++;
		}
	}

	public Optional<KtoPetDetail> fetchDetail(String contentId) {
		JsonNode body = call("/detailPetTour2", "contentId=" + contentId, "contentId=" + contentId, true);
		if (body == null) {
			// 그 레코드만 데이터가 없다 (resultCode 03, HTTP 404): 상세 없음으로 다룬다
			return Optional.empty();
		}
		String wanted = contentId == null ? "" : contentId.strip();
		return items(body, KtoPetDetail.class).stream()
				.filter(d -> d.contentid() != null && wanted.equals(d.contentid().strip()))
				.findFirst();
	}

	/** @param recordLevel true면 데이터 없음(resultCode 03)·HTTP 404를 예외 대신 null 로 돌려준다 */
	private JsonNode call(String operation, String query, String context, boolean recordLevel) {
		// 인증키는 이미 인코딩된 값이므로 build(true)로 다시 인코딩하지 않는다.
		URI uri;
		try {
			uri = UriComponentsBuilder.fromUriString(properties.baseUrl() + operation + "?" + query)
					.queryParam("serviceKey", properties.serviceKey())
					.queryParam("MobileOS", "ETC")
					.queryParam("MobileApp", "PawMap")
					.queryParam("_type", "json")
					.build(true)
					.toUri();
		}
		catch (IllegalArgumentException e) {
			// 예외 메시지에 잘못된 키 값이 그대로 인용되므로 원인을 연결하지 않는다.
			throw new KtoApiException("인증키 형식이 올바르지 않습니다 (Encoding 키를 사용하세요)");
		}
		String text;
		try {
			text = restClient.get().uri(uri).retrieve().body(String.class);
		}
		catch (RestClientResponseException e) {
			if (recordLevel && e.getStatusCode().value() == 404) {
				return null;
			}
			// 예외 메시지·원인에는 요청 URL(인증키)이 들어 있어 연결하지 않는다.
			throw new KtoApiException("KTO 호출 실패: HTTP " + e.getStatusCode().value() + " (" + context + ")");
		}
		catch (RestClientException e) {
			throw new KtoApiException("KTO 호출 실패: " + e.getClass().getSimpleName() + " (" + context + ")");
		}
		if (text == null || text.isBlank()) {
			throw new KtoApiException("KTO 응답이 비어 있습니다 (" + context + ")");
		}
		if (text.stripLeading().startsWith("<")) {
			throw new KtoApiException("KTO가 오류 응답(XML)을 보냈습니다: 한도 초과 또는 인증키 오류일 수 있습니다 (" + context + ")");
		}
		JsonNode root;
		try {
			root = mapper.readTree(text);
		}
		catch (JacksonException e) {
			throw new KtoApiException("KTO 응답을 JSON으로 읽지 못했습니다 (" + context + ")");
		}
		JsonNode response = root.path("response");
		String code = response.path("header").path("resultCode").asString("");
		if (recordLevel && NO_DATA.equals(code)) {
			return null;
		}
		if (!OK.equals(code)) {
			throw new KtoApiException("KTO 결과 코드가 정상이 아닙니다: " + code + " (" + context + ")");
		}
		JsonNode body = response.path("body");
		if (!body.isObject()) {
			throw new KtoApiException("KTO 응답에 body가 없습니다 (" + context + ")");
		}
		return body;
	}

	/** items가 빈 문자열이면 빈 목록, item이 객체 하나면 한 건으로 다룬다. */
	private <T> List<T> items(JsonNode body, Class<T> type) {
		JsonNode item = body.path("items").path("item");
		if (item.isMissingNode() || item.isNull()) {
			return List.of();
		}
		try {
			if (item.isArray()) {
				List<T> list = new ArrayList<>();
				for (JsonNode node : item) {
					list.add(mapper.treeToValue(node, type));
				}
				return list;
			}
			return List.of(mapper.treeToValue(item, type));
		}
		catch (JacksonException e) {
			throw new KtoApiException("KTO 항목을 읽지 못했습니다");
		}
	}
}
