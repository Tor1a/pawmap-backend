package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record Address(@Column(name = "address", length = MAX_LENGTH) String value) {

	public static final int MAX_LENGTH = 255;

	public Address {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("주소는 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("주소는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

}
