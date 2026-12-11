package com.pawmap.place.domain;

/**
 * 반려동물 동반 근거의 출처(공공데이터 또는 회원 제보).
 */
public enum PetDataSource {

	/** 한국관광공사 반려동물 동반여행 API (KorPetTourService2) */
	KTO,

	/** 한국문화정보원 전국 반려동물 동반 가능 문화시설 데이터 */
	KCISA,

	/** 식품의약품안전처 반려동물 동반출입 음식점 (식품안전나라) */
	MFDS,

	/** 회원 제보. 가져오기 대상이 아니다 */
	USER

}
