package com.pawmap.place.domain;

/**
 * 반려동물 추가 요금 여부.
 * <p>
 * 근거가 여럿이면 {@link #combine} 으로 줄인다: 하나라도 {@link #CHARGED} 면 {@link #CHARGED}, {@link #UNKNOWN} 을 뺀
 * 나머지가 모두 {@link #NONE} 이면 {@link #NONE}.
 */
public enum ExtraFeeStatus {

	/** 추가 요금 없음으로 확인 */
	NONE,
	/** 추가 요금 있음 (금액·예치금·견당 요금·"변동" 포함) */
	CHARGED,
	/** 요금 정보 없음 */
	UNKNOWN;

	public ExtraFeeStatus combine(ExtraFeeStatus other) {
		if (this == CHARGED || other == CHARGED) {
			return CHARGED;
		}
		if (this == NONE || other == NONE) {
			return NONE;
		}
		return UNKNOWN;
	}

}
