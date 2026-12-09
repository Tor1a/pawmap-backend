package com.pawmap.place.domain;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class KakaoPlaceMatcherTest {

	private final KakaoPlaceMatcher matcher = new KakaoPlaceMatcher();

	private static final Location HERE = new Location(37.5665, 126.9780);

	/** 북쪽으로 약 m 미터 떨어진 곳 (위도 1도 ≈ 111,195m, 평균 반지름 구 기준) */
	private static Location north(double meters) {
		return new Location(HERE.lat() + meters / 111_195.08, HERE.lng());
	}

	private static KakaoPlaceCandidate candidate(String id, String name, Location location) {
		return new KakaoPlaceCandidate(new KakaoPlaceId(id), new PlaceName(name), location);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "브릭야드|브릭야드", "브릭야드|브릭야드 양평점", "브릭야드 양평점|브릭야드", "서울숲 공원|서울숲(공원)",
			"한국ㆍ현대 미술관|한국·현대미술관", "Pet Cafe|pet-cafe" })
	void 정리한_이름이_같거나_한쪽이_다른_쪽을_포함하고_200m_이내면_연결한다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, north(150)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 정리한_이름의_짧은_쪽이_2자보다_짧으면_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("숲"), HERE, List.of(candidate("100", "서울숲", HERE)))).isEmpty();
		assertThat(matcher.findMatch(new PlaceName("서울숲"), HERE, List.of(candidate("100", "숲", HERE)))).isEmpty();
	}

	@Test
	void 이름이_서로_포함되지_않으면_가까워도_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("멍멍카페"), HERE, List.of(candidate("100", "냥냥카페", HERE))))
			.isEmpty();
	}

	@Test
	void 카카오_이름이_더_긴_후보는_200m까지만_연결한다() {
		PlaceName name = new PlaceName("브릭야드");

		assertThat(matcher.findMatch(name, HERE, List.of(candidate("100", "브릭야드 양평점", north(199.9)))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(name, HERE, List.of(candidate("100", "브릭야드 양평점", north(200.5)))))
			.isEmpty();
	}

	@Test
	void 같은_단계_안에서는_주어진_순서에서_처음_맞는_후보를_고른다() {
		List<KakaoPlaceCandidate> nearestFirst = List.of(candidate("1", "냥냥카페", HERE),
				candidate("2", "브릭야드", north(500)), candidate("3", "브릭야드 양평", north(50)),
				candidate("4", "브릭야드", north(10)), candidate("5", "양평", north(20)));

		assertThat(matcher.findMatch(new PlaceName("브릭야드 양평"), HERE, nearestFirst))
			.contains(new KakaoPlaceId("3"));
	}

	// --- 1단계: 가까운(200m) 포함 — 카카오 이름이 장소 이름에 포함되는 후보가 먼저

	@Test
	void 가까운_부속시설보다_장소_이름에_포함되는_후보를_먼저_고른다() {
		// 실데이터: 기존 규칙은 '궁남지 주차장'(59m)에 연결했다
		List<KakaoPlaceCandidate> nearestFirst = List.of(candidate("1", "궁남지 주차장", north(50)),
				candidate("2", "궁남지", north(150)));

		assertThat(matcher.findMatch(new PlaceName("궁남지"), HERE, nearestFirst)).contains(new KakaoPlaceId("2"));
	}

	@Test
	void 카카오_이름이_장소_이름에_포함되는_후보는_200m_밖이라도_카카오_이름이_더_긴_가까운_후보보다_먼저다() {
		List<KakaoPlaceCandidate> nearestFirst = List.of(candidate("1", "브릭야드 양평점", north(150)),
				candidate("2", "브릭야드", north(300)));

		assertThat(matcher.findMatch(new PlaceName("브릭야드"), HERE, nearestFirst)).contains(new KakaoPlaceId("2"));
	}

	@Test
	void 장소_이름_전체를_담은_후보가_이름_일부만_담은_후보보다_먼저다() {
		// 실데이터 회귀: '배곧한울공원' 이 76m 의 편의점 '한울공원' 에 연결됐다
		PlaceName name = new PlaceName("배곧한울공원");
		Optional<Address> address = Optional.of(new Address("경기도 시흥시 배곧동 3"));

		assertThat(matcher.findMatch(name, address, HERE,
				List.of(candidate("1", "시흥배곧한울공원", north(1)), candidate("2", "한울공원", north(76)))))
			.contains(new KakaoPlaceId("1"));
		assertThat(matcher.findMatch(name, address, HERE,
				List.of(candidate("2", "한울공원", north(1)), candidate("1", "시흥배곧한울공원", north(76)))))
			.contains(new KakaoPlaceId("1"));
	}

	// --- 확장: 장소 이름 앞에 붙은 말은 주소의 지역명만

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "배곧한울공원|경기도 시흥시 배곧동 3|시흥배곧한울공원",
			"둔덕기성|경상남도 거제시 둔덕면 거림리|거제 둔덕기성", "월화거리|강원도 강릉시 임당동|강릉월화거리",
			"월령리선인장군락|제주특별자치도 제주시 한림읍 월령리|제주월령리 선인장군락",
			"방이동고분군|서울특별시 송파구 방이동|서울방이동고분군", "갯골생태공원|경기도 시흥시 동서로 287|시흥갯골생태공원 카페",
			"수변공원|전라남도 무안군 삼향읍 남악리 2621|남악수변공원",
			"서동공원|전라북도 익산시 금마면 고도9길 41-14|금마서동공원",
			"큰엉해안경승지|제주특별자치도 서귀포시 남원읍 태위로 522-17|남원큰엉해안경승지" })
	void 앞에_주소의_행정구역_이름이_붙은_카카오_이름은_연결한다(String name, String address, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), Optional.of(new Address(address)), HERE,
				List.of(candidate("100", kakaoName, north(100)))))
			.contains(new KakaoPlaceId("100"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "감자밭|강원도 춘천시 신북읍 신샘밭로 674|카페감자밭 본점",
			"라온제나|제주특별자치도 서귀포시 안덕면 사계로114번길 54-12|리조트라온제나",
			"산음자연휴양림|경기도 양평군 단월면 고북길 347|국립산음자연휴양림", "도킹|서울특별시 서초구 동산로19길 54|카페도킹" })
	void 앞에_업종_표기가_붙은_카카오_이름은_연결한다(String name, String address, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), Optional.of(new Address(address)), HERE,
				List.of(candidate("100", kakaoName, north(10)))))
			.contains(new KakaoPlaceId("100"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "월미도|인천광역시 중구 북성동1가 98-352|루비관광호텔월미도",
			"남이섬|강원도 춘천시 남산면 남이섬길 1|헤이스쿨스클럽 남이섬", "에이아이|서울특별시 강남구 강남대로110길 32|타인에이아이",
			"평강랜드|경기도 포천시 영북면 우물목길 171-18|마이애니멀스토리in평강랜드",
			"프로방스|경기도 파주시 탄현면 새오리로 69|메종오브제 프로방스", "배곧한울공원|경기도 안산시 단원구|시흥배곧한울공원" })
	void 앞에_주소의_지역명이_아닌_말이_붙은_카카오_이름은_연결하지_않는다(String name, String address, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), Optional.of(new Address(address)), HERE,
				List.of(candidate("100", kakaoName, north(10)))))
			.isEmpty();
	}

	@Test
	void 주소가_없으면_앞에_붙은_말이_있는_카카오_이름은_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("배곧한울공원"), Optional.empty(), HERE,
				List.of(candidate("100", "시흥배곧한울공원", north(1)))))
			.isEmpty();
		assertThat(matcher.findMatch(new PlaceName("코나"), Optional.empty(), HERE,
				List.of(candidate("100", "코나펜션", north(1)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 바로_옆_단계도_앞에_붙은_말은_주소의_지역명만_받는다() {
		// '노을앤바다 펜션'(옹진군) ↔ '영흥도노을앤바다애견동반펜션' 8m: '영흥도' 는 주소의 행정구역 이름(옹진, 영흥)이 아니다
		assertThat(matcher.findMatch(new PlaceName("노을앤바다 펜션"),
				Optional.of(new Address("인천광역시 옹진군 영흥면 영흥서로 465-22")), HERE,
				List.of(candidate("100", "영흥도노을앤바다애견동반펜션", north(8)))))
			.isEmpty();
		assertThat(matcher.findMatch(new PlaceName("노을앤바다 펜션"),
				Optional.of(new Address("인천광역시 옹진군 영흥면 영흥서로 465-22")), HERE,
				List.of(candidate("100", "옹진노을앤바다애견동반펜션", north(8)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 같은_이름은_더_가까운_확장_후보보다_먼저다() {
		assertThat(matcher.findMatch(new PlaceName("브릭야드"), HERE,
				List.of(candidate("1", "브릭야드 양평점", north(10)), candidate("2", "브릭야드", north(150)))))
			.contains(new KakaoPlaceId("2"));
	}

	// --- 가까운(200m) 확장 — 카카오 이름이 장소 이름 + 업종·지점 표기

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "코나|코나펜션", "도기랜드|도기랜드애견카페", "그리다숨|그리다숨 스테이",
			"두젠틀|두젠틀 강남점", "똑똑독|똑똑독 상계본점", "경포코지펜션|경포코지펜션 애견동반" })
	void 카카오_이름이_장소_이름에_업종이나_지점_표기만_붙은_것이면_200m_이내에서_연결한다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, north(150)))))
			.contains(new KakaoPlaceId("100"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "궁남지|궁남지 주차장", "오블리펜션|오블리펜션 전기차충전소", "명지동근린공원|명지동근린공원 개방화장실",
			"향일암|향일암 매표소", "구리한강시민공원|구리한강시민공원 관리사무소", "서동공원|서동공원매점",
			"죽녹원|죽녹원특산품&편의점" })
	void 부속시설만_있으면_연결하지_않는다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, north(10)))))
			.isEmpty();
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "설악해수욕장|CU 설악해수욕장점", "동막해수욕장|메가MGC커피 강화동막해수욕장점",
			"차이나타운|공화춘 차이나타운1호점", "향일암|금오산 향일암분기점" })
	void 장소_이름을_딴_다른_가게는_연결하지_않는다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, HERE)))).isEmpty();
	}

	@Test
	void 바로_옆의_부속시설은_다이스_계수가_높아도_연결하지_않는다() {
		// '제주테디베어뮤지엄' ↔ '제주테디베어뮤지엄 주차장' 은 다이스 약 0.89
		assertThat(matcher.findMatch(new PlaceName("제주테디베어뮤지엄"), HERE,
				List.of(candidate("100", "제주테디베어뮤지엄 주차장", HERE))))
			.isEmpty();
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "서울숲공원|서울숲공원기념품점", "정방폭포|정방폭포기념품점", "국립김해박물관|국립김해박물관 상품점",
			"남애항|남애항정육점", "장사항|장사항 낚시점", "관문체육공원|관문체육공원 스포츠매점", "민둥산|민둥산 증산초교분기점" })
	void 장소_이름_뒤의_가게_종류_점은_지점이_아니라_연결하지_않는다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, HERE)))).isEmpty();
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "두젠틀|두젠틀 강남점", "분카샤|분카샤 을지로점", "개떼놀이터|개떼놀이터 남양주점",
			"똑똑독|똑똑독 상계본점", "펠앤콜|펠앤콜 홍대본점" })
	void 장소_이름_뒤의_지점_표기와_본점은_연결한다(String name, String kakaoName) {
		assertThat(matcher.findMatch(new PlaceName(name), HERE, List.of(candidate("100", kakaoName, north(10)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 지점_이름이_주소의_행정구역_이름이면_길이와_상관없이_받는다() {
		assertThat(KakaoPlaceMatcher.acceptableExtension("서귀포중문점", true, Set.of())).isFalse();
		assertThat(KakaoPlaceMatcher.acceptableExtension("서귀포중문점", true, Set.of("서귀포중문"))).isTrue();
	}

	@Test
	void 지점_표기는_카카오_이름이_장소_이름으로_시작할_때만_받는다() {
		assertThat(KakaoPlaceMatcher.acceptableExtension("강남점", true, Set.of())).isTrue();
		assertThat(KakaoPlaceMatcher.acceptableExtension("강남점", false, Set.of())).isFalse();
		assertThat(KakaoPlaceMatcher.acceptableExtension("상계본점", false, Set.of())).isTrue();
		assertThat(KakaoPlaceMatcher.acceptableExtension("매점", true, Set.of())).isFalse();
		assertThat(KakaoPlaceMatcher.acceptableExtension("애견펜션", false, Set.of())).isTrue();
		assertThat(KakaoPlaceMatcher.acceptableExtension("주차장", true, Set.of())).isFalse();
	}

	@Test
	void 후보가_없으면_비어_있다() {
		assertThat(matcher.findMatch(new PlaceName("브릭야드"), HERE, List.of())).isEmpty();
	}

	@Test
	void 카카오에_요청할_검색_반경은_가장_넓은_단계의_500m다() {
		assertThat(matcher.searchRadiusMeters()).isEqualTo(500);
	}

	// --- 2단계: 넓은 반경(500m) 이름 일치

	@Test
	void 가까운_후보가_없으면_500m_안에서_장소_이름이_카카오_이름을_포함하는_후보를_고른다() {
		// 실데이터: 공공데이터 '사립강원종합박물관', 카카오 '강원종합박물관' 215m
		assertThat(matcher.findMatch(new PlaceName("사립강원종합박물관"), HERE,
				List.of(candidate("100", "강원종합박물관", north(215)))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(new PlaceName("경주솔거미술관"), HERE,
				List.of(candidate("100", "경주솔거미술관", north(499.5)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 넓은_반경은_500m를_넘으면_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("경주솔거미술관"), HERE,
				List.of(candidate("100", "경주솔거미술관", north(500.5)))))
			.isEmpty();
	}

	@Test
	void 넓은_반경에서는_카카오_이름이_더_긴_부속시설이나_다른_지점은_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("곽지해수욕장"), HERE,
				List.of(candidate("100", "곽지해수욕장 유료주차장", north(250)))))
			.isEmpty();
		assertThat(matcher.findMatch(new PlaceName("스타벅스"), HERE,
				List.of(candidate("100", "스타벅스 시청점", north(300)))))
			.isEmpty();
	}

	@Test
	void 넓은_반경에서는_정리한_카카오_이름이_3자보다_짧으면_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("신도"), HERE, List.of(candidate("100", "신도", north(250)))))
			.isEmpty();
		assertThat(matcher.findMatch(new PlaceName("부평 신트리공원"), HERE,
				List.of(candidate("100", "공원", north(250)))))
			.isEmpty();
	}

	@Test
	void 넓은_반경에서는_가까운_부속시설을_건너뛰고_이름이_같은_후보를_고른다() {
		List<KakaoPlaceCandidate> nearestFirst = List.of(candidate("1", "강서한강공원 개화나들목 앞 주차장", north(204)),
				candidate("2", "강서한강공원", north(345)));

		assertThat(matcher.findMatch(new PlaceName("강서 한강공원"), HERE, nearestFirst))
			.contains(new KakaoPlaceId("2"));
	}

	@Test
	void 넓은_반경에서는_카카오_이름이_더_긴_후보를_받지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("브릭야드"), HERE,
				List.of(candidate("100", "브릭야드 양평점", north(250)))))
			.isEmpty();
	}

	// --- 3단계: 바로 옆(30m) 비슷한 이름

	@Test
	void 바로_옆이면_반려동물_수식어와_오타를_정리한_이름이_겹칠_때_연결한다() {
		// 실데이터: 같은 주소(0m)의 '휘게펜션' ↔ '휘게애견팬션'
		assertThat(matcher.findMatch(new PlaceName("휘게펜션"), HERE, List.of(candidate("100", "휘게애견팬션", HERE))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(new PlaceName("로마스파 애견동반 펜션"), HERE,
				List.of(candidate("100", "로마스파펜션", north(1)))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(new PlaceName("전원애견까페"), HERE,
				List.of(candidate("100", "전원애견카페", north(29.5)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 바로_옆이면_바이그램_다이스_계수가_높은_이름도_연결한다() {
		// 실데이터: '계룡시입암리유적공원' ↔ '계룡입암리유적공원' (다이스 약 0.82)
		assertThat(matcher.findMatch(new PlaceName("계룡시입암리유적공원"), HERE,
				List.of(candidate("100", "계룡입암리유적공원", north(1)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 바로_옆이라도_업종이_다른_가게는_앞_글자가_같아도_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("행복카페"), HERE, List.of(candidate("100", "행복약국", north(25)))))
			.isEmpty();
		assertThat(matcher.findMatch(new PlaceName("카페휘바"), HERE,
				List.of(candidate("100", "카페헤세in헤세의정원", north(13)))))
			.isEmpty();
	}

	@Test
	void 바로_옆이라도_서로_다른_업종으로_끝나는_이름은_다이스_계수가_높아도_연결하지_않는다() {
		// 다이스 약 0.82
		assertThat(KakaoPlaceMatcher.diceCoefficient("제주푸른하늘별빛정원카페", "제주푸른하늘별빛정원약국")).isGreaterThan(0.8);
		assertThat(matcher.findMatch(new PlaceName("제주푸른하늘별빛정원카페"), HERE,
				List.of(candidate("100", "제주푸른하늘별빛정원약국", north(5)))))
			.isEmpty();
	}

	@Test
	void 바로_옆에서_같은_업종이거나_한쪽만_업종으로_끝나면_다이스로_연결한다() {
		assertThat(matcher.findMatch(new PlaceName("제주푸른하늘별빛정원카페"), HERE,
				List.of(candidate("100", "제주푸른하늘별빗정원카페", north(5)))))
			.contains(new KakaoPlaceId("100"));
		// '계룡시입암리유적공원' ↔ '계룡입암리유적공원': 둘 다 '공원'
		assertThat(matcher.findMatch(new PlaceName("계룡시입암리유적공원"), HERE,
				List.of(candidate("100", "계룡입암리유적공원", north(1)))))
			.contains(new KakaoPlaceId("100"));
		// '1723 카페' ↔ '카페1723': 한쪽만 업종으로 끝남
		assertThat(matcher.findMatch(new PlaceName("1723 카페"), HERE, List.of(candidate("100", "카페1723", north(8)))))
			.contains(new KakaoPlaceId("100"));
	}

	@Test
	void 업종_표기는_긴_말부터_본다() {
		assertThat(KakaoPlaceMatcher.businessType("행복동물병원")).contains("동물병원");
		assertThat(KakaoPlaceMatcher.businessType("행복병원")).contains("병원");
		assertThat(KakaoPlaceMatcher.businessType("행복")).isEmpty();
		assertThat(KakaoPlaceMatcher.differentBusinessTypes("행복동물병원", "행복병원")).isTrue();
	}

	@Test
	void 바로_옆이라도_부속시설처럼_다이스_계수가_기준보다_낮으면_연결하지_않는다() {
		// 실데이터: '테마공원 선녀와 나무꾼' ↔ '선녀와나무꾼 테마공원 매표소' (다이스 약 0.76)
		assertThat(matcher.findMatch(new PlaceName("테마공원 선녀와 나무꾼"), HERE,
				List.of(candidate("100", "선녀와나무꾼 테마공원 매표소", north(2)))))
			.isEmpty();
	}

	@Test
	void 다이스로_비슷한_이름이라도_30m를_넘으면_연결하지_않는다() {
		assertThat(matcher.findMatch(new PlaceName("계룡시입암리유적공원"), HERE,
				List.of(candidate("100", "계룡입암리유적공원", north(30.5)))))
			.isEmpty();
	}

	@Test
	void 수식어와_오타만_다른_같은_이름은_500m까지_연결한다() {
		assertThat(matcher.findMatch(new PlaceName("휘게펜션"), HERE, List.of(candidate("100", "휘게애견팬션", north(450)))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(new PlaceName("휘게펜션"), HERE, List.of(candidate("100", "휘게애견팬션", north(500.5)))))
			.isEmpty();
	}

	@Test
	void 같은_이름이_2자면_200m까지만_연결한다() {
		assertThat(matcher.findMatch(new PlaceName("신도"), HERE, List.of(candidate("100", "신도", north(199.9)))))
			.contains(new KakaoPlaceId("100"));
		assertThat(matcher.findMatch(new PlaceName("신도"), HERE, List.of(candidate("100", "신도", north(200.5)))))
			.isEmpty();
	}

	@Test
	void 바로_옆_단계는_앞_단계에_맞는_후보가_없을_때만_쓴다() {
		List<KakaoPlaceCandidate> nearestFirst = List.of(candidate("1", "계룡입암리유적공원", north(1)),
				candidate("2", "입암리유적공원", north(300)));

		assertThat(matcher.findMatch(new PlaceName("계룡시입암리유적공원"), HERE, nearestFirst))
			.contains(new KakaoPlaceId("2"));
	}

	@Test
	void 수식어를_빼고_남은_이름의_짧은_쪽이_2자보다_짧으면_포함으로는_연결하지_않는다() {
		assertThat(KakaoPlaceMatcher.namesSimilar("애견 숲", "숲속카페", Set.of())).isFalse();
	}

	@Test
	void 다이스_계수는_코드_포인트_바이그램으로_센다() {
		assertThat(KakaoPlaceMatcher.diceCoefficient("abcd", "abcd")).isEqualTo(1.0);
		assertThat(KakaoPlaceMatcher.diceCoefficient("행복카페", "행복약국")).isCloseTo(1.0 / 3, within(1e-9));
		assertThat(KakaoPlaceMatcher.diceCoefficient("a", "a")).isZero();
		assertThat(KakaoPlaceMatcher.diceCoefficient("aaa", "aa")).isCloseTo(2.0 / 3, within(1e-9));
	}

	@Test
	void 비교용_이름은_오타를_고치고_반려동물_수식어를_뺀다() {
		assertThat(KakaoPlaceMatcher.core("휘게 애견 팬션")).isEqualTo("휘게펜션");
		assertThat(KakaoPlaceMatcher.core("서귀포 늘바다 애견동반 펜션")).isEqualTo("서귀포늘바다펜션");
		assertThat(KakaoPlaceMatcher.core("문경새재 반려동물 힐링센터")).isEqualTo("문경새재힐링센터");
		assertThat(KakaoPlaceMatcher.core("행복 까페")).isEqualTo("행복카페");
	}

	@Test
	void 후보의_필수값이_없으면_만들_수_없다() {
		KakaoPlaceId id = new KakaoPlaceId("1");
		PlaceName name = new PlaceName("브릭야드");

		assertThatThrownBy(() -> new KakaoPlaceCandidate(null, name, HERE))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new KakaoPlaceCandidate(id, null, HERE))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new KakaoPlaceCandidate(id, name, null))
			.isInstanceOf(NullPointerException.class);
	}

}
