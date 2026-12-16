package com.pawmap.place.domain;

/**
 * 장소가 받아 주는 개 크기 (소형 10kg 이하, 중형 11~24kg, 대형 25kg 이상).
 * <p>
 * 근거가 여럿이면 {@link #narrowerOf} 로 가장 좁은 값을 고른다. 좁은 순서는 소형까지 &lt; 중형까지 &lt; 조건 있음 &lt; 대형
 * 가능이고, {@link #UNKNOWN} 은 비교에서 뺀다. 조건 있음은 대형견이 조건에 따라 들어갈 수 있다는 뜻이라 중형까지보다 넓다.
 */
public enum SizeAllowance {

	/** 소형까지 */
	UP_TO_SMALL(1),
	/** 중형까지 */
	UP_TO_MEDIUM(2),
	/** 대형 가능 */
	LARGE_OK(4),
	/** 대형견이 조건(구역·요일·입마개 등)에서만 가능하거나 원문 해석이 갈림 */
	CONDITIONAL(3),
	/** 크기 정보 없음·분류 못 함 */
	UNKNOWN(Integer.MAX_VALUE);

	private final int narrowness;

	SizeAllowance(int narrowness) {
		this.narrowness = narrowness;
	}

	/**
	 * 둘 중 더 좁은 값. {@link #UNKNOWN} 은 다른 값이 있으면 지고, 둘 다 {@link #UNKNOWN} 일 때만 {@link #UNKNOWN} 이다.
	 */
	public SizeAllowance narrowerOf(SizeAllowance other) {
		return other.narrowness < this.narrowness ? other : this;
	}

}
