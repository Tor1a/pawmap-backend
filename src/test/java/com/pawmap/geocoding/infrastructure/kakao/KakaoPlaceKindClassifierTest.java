package com.pawmap.geocoding.infrastructure.kakao;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.pawmap.geocoding.domain.PlaceKind;

class KakaoPlaceKindClassifierTest {

	@ParameterizedTest(name = "{0} -> {1}")
	@CsvSource({ "SW8,STATION", "AT4,TOURIST_SPOT", "PO3,PUBLIC_FACILITY", "SC4,PUBLIC_FACILITY", "PK6,PARKING",
			"AD5,LODGING", "CT1,CULTURE", "FD6,STORE", "CE7,STORE", "CS2,STORE", "PM9,STORE", "BK9,STORE",
			"AG2,STORE", "AC5,STORE", "OL7,STORE", "PS3,STORE", "HP8,HOSPITAL", "MT1,LARGE_RETAIL" })
	void 그룹_코드_18개를_분류한다(String code, PlaceKind expected) {
		assertThat(KakaoPlaceKindClassifier.classify(code, null)).isEqualTo(expected);
	}

	@Test
	void 코드가_대분류보다_먼저다() {
		assertThat(KakaoPlaceKindClassifier.classify("CE7", "가정,생활 > 여가시설")).isEqualTo(PlaceKind.STORE);
		assertThat(KakaoPlaceKindClassifier.classify("AT4", "가정,생활 > 시장")).isEqualTo(PlaceKind.TOURIST_SPOT);
	}

	@ParameterizedTest(name = "{0} -> {1}")
	@CsvSource(delimiter = '|', value = { "여행 > 관광,명소 > 산봉우리|TOURIST_SPOT", "여행 > 공원 > 도시근린공원|TOURIST_SPOT",
			"여행 > 숙박 > 호텔|LODGING", "교통,수송 > 기차,철도 > 기차역 > KTX정차역|STATION",
			"교통,수송 > 교통시설 > 공항|STATION", "교통,수송 > 입출구|STATION",
			"교통,수송 > 자동차 > 전기차 충전소|STORE", "스포츠,레저 > 농구 > 농구장|TOURIST_SPOT",
			"부동산 > 빌딩|BUILDING", "부동산 > 주거시설 > 아파트|BUILDING", "부동산 > 부동산서비스 > 공인중개사|STORE",
			"가정,생활 > 패션 > 의류판매|STORE", "가정,생활 > 생활용품점 > 갑을상점|STORE", "가정,생활 > 화장실|NON_DESTINATION",
			"가정,생활 > 결혼 > 예식장|STORE", "가정,생활 > 백화점 > 사아백화점|LARGE_RETAIL", "가정,생활 > 대형마트 > 자차마트|LARGE_RETAIL",
			"가정,생활 > 상가,아케이드|ARCADE", "가정,생활 > 시장|MARKET_MALL", "가정,생활 > 복합쇼핑몰|MARKET_MALL",
			"가정,생활 > 유아 > 놀이시설 > 놀이터|TOURIST_SPOT", "가정,생활 > 유아 > 놀이시설 > 키즈카페|STORE",
			"서비스,산업 > 관리,운영 > 매표소|NON_DESTINATION", "서비스,산업 > 기업|STORE", "금융,보험 > 금융서비스 > 은행|STORE",
			"의료,건강 > 병원부속시설|HOSPITAL", "음식점 > 카페|STORE", "쇼핑 > 아울렛|STORE",
			"문화,예술 > 문화시설|CULTURE", "문화,예술 > 도서 > 서점|CULTURE", "이슈 > 이벤트 > 페스티벌|EVENT",
			"치안기관 > 대피시설 > 등산대피소|PUBLIC_FACILITY", "사회,공공기관 > 행정기관|PUBLIC_FACILITY",
			"교육,학문 > 연구소|PUBLIC_FACILITY" })
	void 코드가_비면_경로_접두어로_분류한다(String categoryName, PlaceKind expected) {
		assertThat(KakaoPlaceKindClassifier.classify("", categoryName)).isEqualTo(expected);
		assertThat(KakaoPlaceKindClassifier.classify(null, categoryName)).isEqualTo(expected);
	}

	@Test
	void 가장_긴_접두어가_이긴다() {
		assertThat(KakaoPlaceKindClassifier.classify("", "가정,생활 > 시장 > 전통시장")).isEqualTo(PlaceKind.MARKET_MALL);
		assertThat(KakaoPlaceKindClassifier.classify("", "가정,생활 > 시장장터")).isEqualTo(PlaceKind.STORE);
		assertThat(KakaoPlaceKindClassifier.classify("", "가정,생활 > 갑을상점")).isEqualTo(PlaceKind.STORE);
	}

	@Test
	void 모르는_대분류와_빈_값은_모름으로_남긴다() {
		assertThat(KakaoPlaceKindClassifier.classify("", "새대분류 > x")).isEqualTo(PlaceKind.UNKNOWN);
		assertThat(KakaoPlaceKindClassifier.classify("", "")).isEqualTo(PlaceKind.UNKNOWN);
		assertThat(KakaoPlaceKindClassifier.classify("", "   ")).isEqualTo(PlaceKind.UNKNOWN);
		assertThat(KakaoPlaceKindClassifier.classify(null, null)).isEqualTo(PlaceKind.UNKNOWN);
	}

	@Test
	void 모르는_코드는_경로로_분류한다() {
		assertThat(KakaoPlaceKindClassifier.classify("ZZ9", "여행 > 관광,명소")).isEqualTo(PlaceKind.TOURIST_SPOT);
		assertThat(KakaoPlaceKindClassifier.classify("ZZ9", null)).isEqualTo(PlaceKind.UNKNOWN);
	}
}
