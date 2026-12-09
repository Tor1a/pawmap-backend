package com.pawmap.place.domain;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 장소에 해당하는 카카오 장소를 찾는 도메인 서비스.
 * <p>
 * 잘못 연결하면 다른 가게나 부속시설(주차장·화장실·전기차충전소 등)의 상세가 열리므로 애매하면 연결하지 않는다(연결이 없으면
 * 좌표 링크로 대신한다). 아래 단계를 순서대로 적용하고, 앞 단계에서 맞는 후보가 하나라도 있으면 뒤 단계는 보지 않는다. 각 단계
 * 안에서는 가까운 후보부터 보아 처음 맞는 후보를 고른다. 거리는 구면 거리, 이름은 {@link PlaceMatcher#normalize} 로 정리해
 * 비교한다. 장소 이름 전체를 담은 후보가 이름 일부만 담은 후보보다 먼저다(예: '배곧한울공원' 은 편의점 '한울공원' 이 아니라
 * '시흥배곧한울공원').
 * <ol>
 * <li><b>같은 이름</b>: 흔한 오타('팬션'→'펜션', '까페'→'카페')를 고치고 반려동물 수식어('애견', '애견동반' 등)를 뺀 이름이
 * 같다. 그 이름이 {@value #WIDE_MIN_NAME_LENGTH}자 이상이면 {@value #WIDE_MAX_DISTANCE_METERS}m,
 * {@value #NEAR_MIN_NAME_LENGTH}자면 {@value #NEAR_MAX_DISTANCE_METERS}m 이내. 공원·박물관처럼 넓은 곳은 좌표가 수백 m
 * 어긋난다.</li>
 * <li><b>가까운 확장</b>: {@value #NEAR_MAX_DISTANCE_METERS}m 이내, 카카오 이름이 장소 이름을 포함해 더 길고, 장소 이름 뒤에
 * 붙은 말이 {@linkplain #acceptableExtension 업종·지점 표기}뿐이고, 앞에 붙은 말은 없거나 주소의 행정구역 이름(시·도, 시·군·구,
 * 읍·면·동·리. {@link Address#regionNames()}, 주소가 없으면 쓰지 않는다)이나 업종 표기(카페·국립·리조트)다. 예: '코나' ↔ '코나펜션', '두젠틀' ↔ '두젠틀 강남점',
 * '배곧한울공원'(경기도 시흥시) ↔ '시흥배곧한울공원'. 'OO공원 주차장', 'CU OO해수욕장점', '루비관광호텔월미도' 같은 부속시설·다른
 * 가게는 받지 않는다.</li>
 * <li><b>가까운 포함</b>: {@value #NEAR_MAX_DISTANCE_METERS}m 이내, 카카오 이름이 {@value #NEAR_MIN_NAME_LENGTH}자 이상이고
 * 장소 이름에 포함된다.</li>
 * <li><b>넓은 반경 포함</b>: {@value #WIDE_MAX_DISTANCE_METERS}m 이내, 카카오 이름이 {@value #WIDE_MIN_NAME_LENGTH}자 이상이고
 * 장소 이름에 포함된다.</li>
 * <li><b>바로 옆 비슷한 이름</b>: {@value #CLOSE_MAX_DISTANCE_METERS}m 이내, 오타·수식어를 정리한 이름으로 포함·확장 규칙을 다시
 * 보거나, 서로 포함하지 않으면 글자 바이그램 다이스 계수가 {@value #CLOSE_MIN_DICE} 이상. 두 이름이 서로 다른 업종 표기('카페',
 * '약국' 등)로 끝나면 먼저 거른다. 예: '로마스파 애견동반 펜션' ↔
 * '로마스파펜션'. 업종 단어('카페', '약국')는 빼지 않으므로 '행복카페' ↔ '행복약국' 은 다른 장소다.</li>
 * </ol>
 */
public final class KakaoPlaceMatcher {

	static final int NEAR_MAX_DISTANCE_METERS = 200;

	static final int NEAR_MIN_NAME_LENGTH = 2;

	static final int WIDE_MAX_DISTANCE_METERS = 500;

	static final int WIDE_MIN_NAME_LENGTH = 3;

	static final int CLOSE_MAX_DISTANCE_METERS = 30;

	static final double CLOSE_MIN_DICE = 0.8;

	/**
	 * 같은 장소라도 출처마다 붙이거나 빼는 반려동물 수식어. 업종을 바꾸지 않는 말만 둔다. 긴 말을 먼저 지운다('애견동반' 을
	 * '애견' 보다 먼저).
	 */
	private static final List<String> PET_DESCRIPTORS = List.of("애견동반", "반려견동반", "반려동물동반", "애견", "반려견",
			"반려동물", "동반");

	/** 흔한 오타 → 표준 표기 */
	private static final Map<String, String> TYPOS = Map.of("팬션", "펜션", "까페", "카페");

	/** 장소 이름 뒤에 붙어도 같은 장소로 보는 업종 표기(수식어·오타를 정리한 뒤). 빈 문자열은 수식어만 붙은 경우다. */
	private static final Set<String> TYPE_SUFFIXES = Set.of("", "펜션", "카페", "리조트", "게스트하우스", "스테이", "풀빌라",
			"풀빌라펜션");

	/** 장소 이름 앞에 붙어도 같은 장소로 보는 업종 표기(수식어·오타를 정리한 뒤) */
	private static final Set<String> TYPE_PREFIXES = Set.of("카페", "국립", "리조트");

	/**
	 * 이름 끝에 오면 업종을 드러내는 말(수식어·오타를 정리한 뒤). 바로 옆 단계에서 두 이름이 서로 다른 업종으로 끝나면 비슷해도
	 * 다른 가게다. 긴 말부터 본다('동물병원' 을 '병원' 보다 먼저).
	 */
	private static final List<String> BUSINESS_TYPES = Stream
		.of("카페", "커피", "약국", "식당", "펜션", "호텔", "모텔", "병원", "동물병원", "미용실", "편의점", "주차장", "화장실",
				"게스트하우스", "리조트", "캠핑장", "야영장", "박물관", "미술관", "공원", "놀이터", "유치원", "마트", "베이커리", "치킨",
				"민박", "수영장", "전망대", "매표소", "충전소")
		.sorted(Comparator.comparingInt(String::length).reversed())
		.toList();

	/**
	 * '…점' 앞에 오면 지점이 아니라 가게 종류를 뜻하는 말. 예: 기념품점, 상품점, 정육점, 낚시점, 매점, 편의점, 분기점.
	 */
	private static final List<String> SHOP_WORDS = List.of("기념품", "상품", "특산품", "판매", "대리", "음식", "정육", "낚시",
			"편의", "분기", "매", "잡화", "문구", "할인", "전문", "철물", "식품", "용품", "직판");

	/** 지점 이름('강남점' 의 '강남')으로 보는 길이(코드 포인트) */
	static final int MIN_BRANCH_NAME_LENGTH = 2;

	static final int MAX_BRANCH_NAME_LENGTH = 4;

	/**
	 * 주소를 모르는 장소에 해당하는 카카오 장소를 찾는다. 확장 규칙에서 장소 이름 앞에 붙은 말을 받지 않는다.
	 * @see #findMatch(PlaceName, Optional, Location, List)
	 */
	public Optional<KakaoPlaceId> findMatch(PlaceName name, Location location,
			List<KakaoPlaceCandidate> nearestFirst) {
		return findMatch(name, Optional.empty(), location, nearestFirst);
	}

	/**
	 * 후보 중 장소와 같은 카카오 장소를 찾는다.
	 * @param address 장소 주소. 확장 규칙에서 장소 이름 앞에 붙어도 되는 지역명({@link Address#regionNames()})을 얻는다. 없으면
	 * 앞에 붙은 말을 받지 않는다
	 * @param nearestFirst 장소 좌표에서 가까운 순으로 정렬한 후보
	 * @return 단계 순서대로 보아 처음 맞는 후보의 카카오 장소 ID
	 */
	public Optional<KakaoPlaceId> findMatch(PlaceName name, Optional<Address> address, Location location,
			List<KakaoPlaceCandidate> nearestFirst) {
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(address, "address");
		Objects.requireNonNull(location, "location");
		Objects.requireNonNull(nearestFirst, "nearestFirst");
		String place = PlaceMatcher.normalize(name.value());
		String placeCore = core(name.value());
		Set<String> regions = address.map(KakaoPlaceMatcher::normalizedRegionNames).orElse(Set.of());
		return firstMatch(nearestFirst, location, sameNameMaxDistanceMeters(placeCore),
				kakaoName -> placeCore.equals(core(kakaoName)))
			.or(() -> firstMatch(nearestFirst, location, NEAR_MAX_DISTANCE_METERS,
					kakaoName -> extendsWithType(place, PlaceMatcher.normalize(kakaoName), regions)))
			.or(() -> firstMatch(nearestFirst, location, NEAR_MAX_DISTANCE_METERS,
					kakaoName -> contains(place, PlaceMatcher.normalize(kakaoName), NEAR_MIN_NAME_LENGTH)))
			.or(() -> firstMatch(nearestFirst, location, WIDE_MAX_DISTANCE_METERS,
					kakaoName -> contains(place, PlaceMatcher.normalize(kakaoName), WIDE_MIN_NAME_LENGTH)))
			.or(() -> firstMatch(nearestFirst, location, CLOSE_MAX_DISTANCE_METERS,
					kakaoName -> namesSimilar(name.value(), kakaoName, regions)));
	}

	/** 비교용으로 정리한 주소의 지역명. 정리한 뒤 2자보다 짧으면 뺀다. */
	static Set<String> normalizedRegionNames(Address address) {
		return address.regionNames()
			.stream()
			.map(PlaceMatcher::normalize)
			.filter(region -> codePointLength(region) >= NEAR_MIN_NAME_LENGTH)
			.collect(Collectors.toUnmodifiableSet());
	}

	/**
	 * 같은 이름 단계의 거리. 이름이 짧을수록 같은 이름의 다른 장소가 흔하므로 좁힌다. 2자보다 짧으면 이 단계를 쓰지 않는다(-1).
	 */
	static int sameNameMaxDistanceMeters(String placeCore) {
		int length = codePointLength(placeCore);
		if (length >= WIDE_MIN_NAME_LENGTH) {
			return WIDE_MAX_DISTANCE_METERS;
		}
		return length >= NEAR_MIN_NAME_LENGTH ? NEAR_MAX_DISTANCE_METERS : -1;
	}

	/**
	 * 카카오에 후보를 요청할 반경(미터). 가장 넓은 단계의 거리다. 이 반경 안의 카카오 장소를 가까운 순으로 {@link #findMatch} 에
	 * 넘긴다.
	 */
	public int searchRadiusMeters() {
		return WIDE_MAX_DISTANCE_METERS;
	}

	/**
	 * @param kakaoNameRule 후보의 카카오 이름(원래 이름)에 대한 규칙
	 */
	private static Optional<KakaoPlaceId> firstMatch(List<KakaoPlaceCandidate> nearestFirst, Location location,
			int maxDistanceMeters, Predicate<String> kakaoNameRule) {
		return nearestFirst.stream()
			.filter(candidate -> location.distanceMetersTo(candidate.location()) <= maxDistanceMeters)
			.filter(candidate -> kakaoNameRule.test(candidate.name().value()))
			.map(KakaoPlaceCandidate::kakaoPlaceId)
			.findFirst();
	}

	/**
	 * 정리한 카카오 이름이 {@code minLength}자 이상이고 정리한 장소 이름에 포함된다(같아도 된다).
	 */
	static boolean contains(String place, String kakao, int minLength) {
		return codePointLength(kakao) >= minLength && place.contains(kakao);
	}

	/**
	 * 정리한 카카오 이름이 정리한 장소 이름({@value #NEAR_MIN_NAME_LENGTH}자 이상)을 포함해 더 길고, 장소 이름이 처음 나온 곳
	 * 앞에 붙은 말은 없거나 장소의 지역명({@code regions} 중 하나, 예: '시흥배곧한울공원' 의 '시흥') 또는 업종 표기(카페·국립·리조트,
	 * 예: '카페감자밭 본점')이며, 뒤에 붙은 말이
	 * {@link #acceptableExtension} 이다. 앞에 다른 말이 붙으면(예: '루비관광호텔월미도') 장소 이름을 딴 다른 가게로 본다.
	 * @param regions 정리한 지역명
	 */
	static boolean extendsWithType(String place, String kakao, Set<String> regions) {
		if (codePointLength(place) < NEAR_MIN_NAME_LENGTH || kakao.length() <= place.length()) {
			return false;
		}
		int index = kakao.indexOf(place);
		if (index < 0) {
			return false;
		}
		String prefix = kakao.substring(0, index);
		return (prefix.isEmpty() || regions.contains(prefix) || TYPE_PREFIXES.contains(core(prefix)))
				&& acceptableExtension(kakao.substring(index + place.length()), index == 0, regions);
	}

	/**
	 * 장소 이름 뒤에 붙어도 같은 장소로 보는 말인지. 수식어·오타를 정리한 뒤 다음 중 하나여야 한다.
	 * <ul>
	 * <li>없음(수식어만 붙음) 또는 업종 표기: 펜션, 카페, 리조트, 게스트하우스, 스테이, 풀빌라, 풀빌라펜션</li>
	 * <li>'…본점'</li>
	 * <li>카카오 이름이 장소 이름으로 시작할 때만, 지점 표기 '&lt;지점 이름&gt;점'. 지점 이름은 장소 주소의 행정구역 이름이거나,
	 * {@value #MIN_BRANCH_NAME_LENGTH}~{@value #MAX_BRANCH_NAME_LENGTH}자이면서 가게 종류를 뜻하는 말({@link #SHOP_WORDS})로
	 * 끝나지 않아야 한다. 예: '강남점', '을지로점'은 받고 '기념품점', '매점', '스포츠매점', '정육점'은 받지 않는다. 앞에 다른 말이
	 * 붙은 '…점'(예: 'CU OO해수욕장점', '메가MGC커피 OO점')은 그 장소 이름을 딴 다른 가게다.</li>
	 * </ul>
	 * @param placeNameFirst 카카오 이름이 장소 이름으로 시작하는지
	 * @param regions 정리한 지역명
	 */
	static boolean acceptableExtension(String suffix, boolean placeNameFirst, Set<String> regions) {
		String rest = core(suffix);
		if (TYPE_SUFFIXES.contains(rest) || rest.endsWith("본점")) {
			return true;
		}
		if (!placeNameFirst || !rest.endsWith("점")) {
			return false;
		}
		String branch = rest.substring(0, rest.length() - 1);
		if (regions.contains(branch)) {
			return true;
		}
		int length = codePointLength(branch);
		return length >= MIN_BRANCH_NAME_LENGTH && length <= MAX_BRANCH_NAME_LENGTH
				&& SHOP_WORDS.stream().noneMatch(branch::endsWith);
	}

	/**
	 * 바로 옆 단계의 이름 규칙. 수식어·오타를 정리한 이름으로
	 * <ul>
	 * <li>두 이름이 서로 다른 업종({@link #businessType})으로 끝나면 다르다(예: '…정원카페' ↔ '…정원약국').</li>
	 * <li>카카오 이름이 {@value #NEAR_MIN_NAME_LENGTH}자 이상이고 장소 이름에 포함되면 같다.</li>
	 * <li>카카오 이름이 장소 이름을 포함해 더 길면 {@link #extendsWithType} 로만 판단한다(부속시설은 다이스가 높아도 받지
	 * 않는다).</li>
	 * <li>서로 포함하지 않으면 바이그램 다이스 계수가 {@value #CLOSE_MIN_DICE} 이상이면 같다.</li>
	 * </ul>
	 */
	static boolean namesSimilar(String placeName, String kakaoName, Set<String> regions) {
		String place = core(placeName);
		String kakao = core(kakaoName);
		if (differentBusinessTypes(place, kakao)) {
			return false;
		}
		if (contains(place, kakao, NEAR_MIN_NAME_LENGTH)) {
			return true;
		}
		if (kakao.length() > place.length() && kakao.contains(place)) {
			return extendsWithType(place, kakao, regions);
		}
		return diceCoefficient(place, kakao) >= CLOSE_MIN_DICE;
	}

	/**
	 * 정리한 이름이 끝나는 업종 표기. 없으면 비어 있다.
	 */
	static Optional<String> businessType(String name) {
		return BUSINESS_TYPES.stream().filter(name::endsWith).findFirst();
	}

	/** 두 이름이 모두 업종 표기로 끝나고 그 업종이 다른지. 한쪽만 업종으로 끝나면 다르다고 보지 않는다. */
	static boolean differentBusinessTypes(String a, String b) {
		Optional<String> aType = businessType(a);
		Optional<String> bType = businessType(b);
		return aType.isPresent() && bType.isPresent() && !aType.equals(bType);
	}

	/**
	 * 정리한 이름에서 흔한 오타를 고치고 반려동물 수식어를 뺀다.
	 */
	static String core(String name) {
		String result = PlaceMatcher.normalize(name);
		for (Map.Entry<String, String> typo : TYPOS.entrySet()) {
			result = result.replace(typo.getKey(), typo.getValue());
		}
		for (String descriptor : PET_DESCRIPTORS) {
			result = result.replace(descriptor, "");
		}
		return result;
	}

	/**
	 * 두 문자열의 글자(코드 포인트) 바이그램 다이스 계수. 같은 바이그램이 여러 번 나오면 그 횟수까지 센다. 바이그램이 없으면
	 * (1자 이하) 0이다.
	 */
	static double diceCoefficient(String a, String b) {
		Map<String, Integer> aBigrams = bigrams(a);
		Map<String, Integer> bBigrams = bigrams(b);
		int aTotal = total(aBigrams);
		int bTotal = total(bBigrams);
		if (aTotal == 0 || bTotal == 0) {
			return 0;
		}
		int common = 0;
		for (Map.Entry<String, Integer> entry : aBigrams.entrySet()) {
			common += Math.min(entry.getValue(), bBigrams.getOrDefault(entry.getKey(), 0));
		}
		return 2.0 * common / (aTotal + bTotal);
	}

	private static Map<String, Integer> bigrams(String value) {
		int[] codePoints = value.codePoints().toArray();
		Map<String, Integer> result = new HashMap<>();
		for (int i = 0; i + 1 < codePoints.length; i++) {
			result.merge(new String(codePoints, i, 2), 1, Integer::sum);
		}
		return result;
	}

	private static int total(Map<String, Integer> counts) {
		return counts.values().stream().mapToInt(Integer::intValue).sum();
	}

	private static int codePointLength(String value) {
		return value.codePointCount(0, value.length());
	}

}
