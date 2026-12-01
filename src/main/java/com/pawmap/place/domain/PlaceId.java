package com.pawmap.place.domain;

public record PlaceId(long value) {

	public PlaceId {
		if (!isValid(value)) {
			throw new IllegalArgumentException("PlaceId는 양수여야 합니다: " + value);
		}
	}

	/**
	 * PlaceId가 될 수 있는 값인지. 외부 입력을 예외 없이 판별할 때 쓴다.
	 */
	public static boolean isValid(long value) {
		return value > 0;
	}

}
