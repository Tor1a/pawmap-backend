package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record PlaceName(@Column(name = "name", nullable = false, length = MAX_LENGTH) String value) {

	public static final int MAX_LENGTH = 100;

	public PlaceName {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("장소 이름은 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("장소 이름은 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

}
