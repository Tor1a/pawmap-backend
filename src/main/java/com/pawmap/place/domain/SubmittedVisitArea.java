package com.pawmap.place.domain;

/**
 * 회원이 제보하며 고른 동반 구역. 제보 근거의 동반 범위({@link AccompanyScope})가 된다.
 */
public enum SubmittedVisitArea {

	/** 실내까지 함께 들어갔다 → 전 구역 */
	INDOOR(AccompanyScope.ALL_AREAS),

	/** 실외·테라스만 → 일부 구역 */
	OUTDOOR_ONLY(AccompanyScope.PARTIAL),

	/** 일부 구역만 → 일부 구역 */
	PARTIAL(AccompanyScope.PARTIAL);

	private final AccompanyScope scope;

	SubmittedVisitArea(AccompanyScope scope) {
		this.scope = scope;
	}

	public AccompanyScope scope() {
		return scope;
	}

}
