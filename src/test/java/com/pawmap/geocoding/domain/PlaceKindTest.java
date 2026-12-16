package com.pawmap.geocoding.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PlaceKindTest {

	@ParameterizedTest
	@EnumSource(value = PlaceKind.class,
			names = { "STORE", "HOSPITAL", "LARGE_RETAIL", "ARCADE", "NON_DESTINATION", "EVENT" })
	void 가게_병원_대형마트와_백화점_상가_이벤트_목적지_아닌_시설은_후보에서_뺀다(PlaceKind kind) {
		assertThat(kind.excludedFromCandidates()).isTrue();
	}

	@ParameterizedTest
	@EnumSource(value = PlaceKind.class, names = { "STATION", "TOURIST_SPOT", "PUBLIC_FACILITY", "PARKING", "LODGING",
			"CULTURE", "MARKET_MALL", "BUILDING", "UNKNOWN" })
	void 역_명소_공공_주차장_숙박_문화_시장_건물_모름은_남긴다(PlaceKind kind) {
		assertThat(kind.excludedFromCandidates()).isFalse();
	}

	@Test
	void 정의된_종류는_열다섯_개다() {
		assertThat(PlaceKind.values()).hasSize(15);
	}

	// 대표 결정(2026-12-15): 병원 뺌, 대형마트·백화점 뺌, 지하상가·상가 뺌, 이벤트·축제 뺌.
	@Test
	void 대표_결정_뺌_병원_대형마트_백화점_상가_이벤트() {
		assertThat(PlaceKind.HOSPITAL.excludedFromCandidates()).isTrue();
		assertThat(PlaceKind.LARGE_RETAIL.excludedFromCandidates()).isTrue();
		assertThat(PlaceKind.ARCADE.excludedFromCandidates()).isTrue();
		assertThat(PlaceKind.EVENT.excludedFromCandidates()).isTrue();
	}

	// 대표 결정(2026-12-15): 숙박·문화시설·전통시장·복합쇼핑몰·서점·주차장·역·명소 남김.
	@Test
	void 대표_결정_남김_숙박_문화시설_시장_쇼핑몰_주차장_역_명소() {
		assertThat(PlaceKind.LODGING.excludedFromCandidates()).isFalse();
		assertThat(PlaceKind.CULTURE.excludedFromCandidates()).isFalse();
		assertThat(PlaceKind.MARKET_MALL.excludedFromCandidates()).isFalse();
		assertThat(PlaceKind.PARKING.excludedFromCandidates()).isFalse();
		assertThat(PlaceKind.STATION.excludedFromCandidates()).isFalse();
		assertThat(PlaceKind.TOURIST_SPOT.excludedFromCandidates()).isFalse();
	}
}
