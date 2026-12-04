package com.pawmap.place.domain;

/**
 * 반려동물이 함께 들어갈 수 있는 구역.
 */
public enum AccompanyScope {

	/** 전 구역 동반 가능 */
	ALL_AREAS,

	/** 일부 구역만 동반 가능 (예: 야외만) */
	PARTIAL,

	/** 출처가 밝히지 않음 */
	UNKNOWN

}
