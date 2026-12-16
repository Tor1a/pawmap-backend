package com.pawmap.geocoding.infrastructure.kakao;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.pawmap.geocoding.domain.PlaceKind;

/**
 * 카카오 키워드 검색 문서의 {@code category_group_code}·{@code category_name}을 도메인 {@link PlaceKind}로 옮긴다.
 * 판별 순서: 그룹 코드 표, 코드가 없거나 모르는 코드면 {@code category_name} 경로 접두어 표(가장 긴 접두어가 이김), 그래도 모르면
 * UNKNOWN. 무엇을 후보에서 뺄지는 {@link PlaceKind#excludedFromCandidates()}가 정한다.
 */
final class KakaoPlaceKindClassifier {

	private static final String PATH_SEPARATOR = " > ";

	private static final Map<String, PlaceKind> BY_GROUP_CODE = Map.ofEntries(
			Map.entry("SW8", PlaceKind.STATION), Map.entry("AT4", PlaceKind.TOURIST_SPOT),
			Map.entry("PO3", PlaceKind.PUBLIC_FACILITY), Map.entry("SC4", PlaceKind.PUBLIC_FACILITY),
			Map.entry("PK6", PlaceKind.PARKING), Map.entry("AD5", PlaceKind.LODGING),
			Map.entry("CT1", PlaceKind.CULTURE), Map.entry("FD6", PlaceKind.STORE), Map.entry("CE7", PlaceKind.STORE),
			Map.entry("CS2", PlaceKind.STORE), Map.entry("PM9", PlaceKind.STORE), Map.entry("BK9", PlaceKind.STORE),
			Map.entry("AG2", PlaceKind.STORE), Map.entry("AC5", PlaceKind.STORE), Map.entry("OL7", PlaceKind.STORE),
			Map.entry("PS3", PlaceKind.STORE), Map.entry("HP8", PlaceKind.HOSPITAL),
			Map.entry("MT1", PlaceKind.LARGE_RETAIL));

	private record PathRule(List<String> prefix, PlaceKind kind) {
		static PathRule of(PlaceKind kind, String... segments) {
			return new PathRule(List.of(segments), kind);
		}
	}

	private static final List<PathRule> BY_PATH = List.of(
			PathRule.of(PlaceKind.TOURIST_SPOT, "여행"),
			PathRule.of(PlaceKind.LODGING, "여행", "숙박"),
			PathRule.of(PlaceKind.STATION, "교통,수송"),
			PathRule.of(PlaceKind.STORE, "교통,수송", "자동차"),
			PathRule.of(PlaceKind.TOURIST_SPOT, "스포츠,레저"),
			PathRule.of(PlaceKind.BUILDING, "부동산"),
			PathRule.of(PlaceKind.STORE, "부동산", "부동산서비스"),
			// 가정,생활은 중분류가 거의 다 가게라 기본이 STORE이고 아래 예외만 남긴다.
			PathRule.of(PlaceKind.STORE, "가정,생활"),
			PathRule.of(PlaceKind.LARGE_RETAIL, "가정,생활", "백화점"),
			PathRule.of(PlaceKind.LARGE_RETAIL, "가정,생활", "대형마트"),
			PathRule.of(PlaceKind.ARCADE, "가정,생활", "상가,아케이드"),
			PathRule.of(PlaceKind.NON_DESTINATION, "가정,생활", "화장실"),
			PathRule.of(PlaceKind.MARKET_MALL, "가정,생활", "시장"),
			PathRule.of(PlaceKind.MARKET_MALL, "가정,생활", "복합쇼핑몰"),
			PathRule.of(PlaceKind.TOURIST_SPOT, "가정,생활", "유아", "놀이시설", "놀이터"),
			PathRule.of(PlaceKind.STORE, "서비스,산업"),
			PathRule.of(PlaceKind.NON_DESTINATION, "서비스,산업", "관리,운영"),
			PathRule.of(PlaceKind.STORE, "금융,보험"),
			PathRule.of(PlaceKind.HOSPITAL, "의료,건강"),
			PathRule.of(PlaceKind.STORE, "음식점"),
			PathRule.of(PlaceKind.STORE, "쇼핑"),
			PathRule.of(PlaceKind.CULTURE, "문화,예술"),
			PathRule.of(PlaceKind.EVENT, "이슈"),
			PathRule.of(PlaceKind.PUBLIC_FACILITY, "치안기관"),
			PathRule.of(PlaceKind.PUBLIC_FACILITY, "사회,공공기관"),
			PathRule.of(PlaceKind.PUBLIC_FACILITY, "교육,학문"));

	private KakaoPlaceKindClassifier() {
	}

	static PlaceKind classify(String groupCode, String categoryName) {
		if (groupCode != null) {
			PlaceKind byCode = BY_GROUP_CODE.get(groupCode.strip());
			if (byCode != null) {
				return byCode;
			}
		}
		if (categoryName == null || categoryName.isBlank()) {
			return PlaceKind.UNKNOWN;
		}
		List<String> path = Arrays.stream(categoryName.split(PATH_SEPARATOR.strip())).map(String::strip).toList();
		PathRule best = null;
		for (PathRule rule : BY_PATH) {
			if (startsWith(path, rule.prefix()) && (best == null || rule.prefix().size() > best.prefix().size())) {
				best = rule;
			}
		}
		return best == null ? PlaceKind.UNKNOWN : best.kind();
	}

	private static boolean startsWith(List<String> path, List<String> prefix) {
		return path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
	}
}
