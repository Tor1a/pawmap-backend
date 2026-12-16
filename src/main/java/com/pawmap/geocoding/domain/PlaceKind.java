package com.pawmap.geocoding.domain;

/**
 * 장소 후보의 업종 구분. 지명 검색 후보에서 "무엇을 가게로 보고 뺄 것인가"는 이 구분과 {@link #excludedFromCandidates()}가
 * 정한다. 카카오 코드를 이 값으로 옮기는 일은 infrastructure가 한다.
 */
public enum PlaceKind {

	/** 지하철역·기차역·공항·터미널 등 교통 위치. */
	STATION(false),
	/** 관광명소·공원·레저 시설. */
	TOURIST_SPOT(false),
	/** 공공기관·학교·대피소 등. */
	PUBLIC_FACILITY(false),
	/** 주차장. */
	PARKING(false),
	/** 숙박(호텔·리조트 등). 대표 결정으로 남긴다. */
	LODGING(false),
	/** 박물관·미술관·공연장·서점 등 문화시설. 대표 결정으로 남긴다. */
	CULTURE(false),
	/** 전통시장·복합쇼핑몰. */
	MARKET_MALL(false),
	/** 건물·아파트 단지 이름. */
	BUILDING(false),
	/** 음식점·카페·편의점·은행·학원·미용실 등 가게·영업점. 후보에서 뺀다. */
	STORE(true),
	/** 병원·의원. 대표 결정으로 뺀다(큰 병원 이름으로도 찾지 못한다). */
	HOSPITAL(true),
	/** 대형마트·백화점. 대표 결정으로 뺀다. */
	LARGE_RETAIL(true),
	/** 상가·지하상가 등 가게 모음. 대표 결정으로 뺀다. */
	ARCADE(true),
	/** 공중화장실·매표소·관리사업소처럼 목적지로 쓸 수 없는 시설. 후보에서 뺀다. */
	NON_DESTINATION(true),
	/** 이벤트·축제. 장소가 아니라서 뺀다. */
	EVENT(true),
	/** 업종을 알 수 없음. 잘못 빼는 것보다 낫기 때문에 남긴다. */
	UNKNOWN(false);

	private final boolean excluded;

	PlaceKind(boolean excluded) {
		this.excluded = excluded;
	}

	public boolean excludedFromCandidates() {
		return excluded;
	}
}
