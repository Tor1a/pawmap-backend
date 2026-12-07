package com.pawmap.place.infrastructure.kcisa;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * odcloud 반려동물 동반 문화시설 API를 처음부터 끝까지 페이지 순회하며 가져온다.
 */
public class KcisaApiClient {

	private final RestClient restClient;
	private final KcisaProperties properties;

	public KcisaApiClient(RestClient.Builder builder, KcisaProperties properties) {
		this.restClient = builder.build();
		this.properties = properties;
	}

	public List<KcisaFacilityRow> fetchAll() {
		List<KcisaFacilityRow> rows = new ArrayList<>();
		int page = 1;
		Integer firstTotal = null;
		// 페이지 본문 전체가 앞 페이지와 같으면(행 순서 무시, 행별 등장 횟수 기준) 서버가 같은 페이지를 반복해 준 것이다 (개별 중복 행은 정상)
		Set<Map<KcisaFacilityRow, Long>> seenBodies = new HashSet<>();
		while (true) {
			KcisaPage result = fetchPage(page);
			validate(result, page);
			if (firstTotal == null) {
				firstTotal = result.totalCount();
			}
			else if (!firstTotal.equals(result.totalCount())) {
				throw new KcisaApiException("KCISA totalCount가 페이지마다 다릅니다: " + firstTotal + " -> "
						+ result.totalCount() + " (page=" + page + ")");
			}
			Map<KcisaFacilityRow, Long> body = result.data().stream()
					.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
			if (!seenBodies.add(body)) {
				throw new KcisaApiException("KCISA 페이지 " + page + "의 본문이 앞 페이지와 같습니다");
			}
			rows.addAll(result.data());
			int total = result.totalCount();
			if (rows.size() >= total || result.data().isEmpty()) {
				if (rows.size() != total) {
					throw new KcisaApiException("모은 행 수(" + rows.size() + ")가 totalCount(" + total + ")와 다릅니다");
				}
				return rows;
			}
			page++;
		}
	}

	private KcisaPage fetchPage(int page) {
		// 인증키는 이미 인코딩된 값이므로 build(true)로 다시 인코딩하지 않는다.
		URI uri;
		try {
			uri = UriComponentsBuilder.fromUriString(properties.baseUrl() + properties.path())
					.queryParam("page", page)
					.queryParam("perPage", properties.pageSize())
					.queryParam("serviceKey", properties.serviceKey())
					.build(true)
					.toUri();
		}
		catch (IllegalArgumentException e) {
			// 예외 메시지에 잘못된 키 값이 그대로 인용되므로 원인을 연결하지 않는다.
			throw new KcisaApiException("인증키 형식이 올바르지 않습니다 (Encoding 키를 사용하세요)");
		}
		try {
			KcisaPage body = restClient.get().uri(uri).retrieve().body(KcisaPage.class);
			if (body == null) {
				throw new KcisaApiException("KCISA 응답이 비어 있습니다 (page=" + page + ")");
			}
			return body;
		}
		catch (RestClientResponseException e) {
			// 예외 메시지·원인에는 요청 URL(인증키)이 들어 있어 연결하지 않는다.
			throw new KcisaApiException("KCISA 호출 실패: HTTP " + e.getStatusCode().value() + " (page=" + page + ")");
		}
		catch (RestClientException e) {
			throw new KcisaApiException("KCISA 호출 실패: " + e.getClass().getSimpleName() + " (page=" + page + ")");
		}
	}

	private void validate(KcisaPage result, int page) {
		int pageSize = properties.pageSize();
		if (result.data() == null || result.totalCount() == null || result.currentCount() == null) {
			throw new KcisaApiException("KCISA 응답에 data/totalCount/currentCount가 없습니다 (page=" + page + ")");
		}
		if (result.page() == null || result.page() != page) {
			throw new KcisaApiException("KCISA 응답의 page가 요청과 다릅니다: 요청=" + page + ", 응답=" + result.page());
		}
		if (result.perPage() == null || result.perPage() != pageSize) {
			throw new KcisaApiException(
					"KCISA 응답의 perPage가 요청과 다릅니다: 요청=" + pageSize + ", 응답=" + result.perPage() + " (page=" + page + ")");
		}
		if (result.currentCount() != result.data().size()) {
			throw new KcisaApiException("KCISA 페이지 건수 불일치: currentCount=" + result.currentCount() + ", data="
					+ result.data().size() + " (page=" + page + ")");
		}
		// 중간 페이지가 짧거나 마지막 페이지가 넘치면 합계가 우연히 맞아도 행이 빠지거나 겹친 것이다
		long expected = Math.min(pageSize, (long) result.totalCount() - (long) (page - 1) * pageSize);
		if (result.data().size() != Math.max(expected, 0)) {
			throw new KcisaApiException("KCISA 페이지 행 수가 기대와 다릅니다: 기대=" + Math.max(expected, 0) + ", 응답="
					+ result.data().size() + " (page=" + page + ")");
		}
	}
}
