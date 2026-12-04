package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 출처 안에서 원본 레코드를 가리키는 ID. 한국관광공사는 contentid, 원본 ID가 없는 한국문화정보원은 이름과 주소로 만든 값이다.
 */
@Embeddable
public record SourceRecordId(@Column(name = "source_record_id", nullable = false, length = MAX_LENGTH) String value) {

	public static final int MAX_LENGTH = 200;

	public SourceRecordId {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("원본 레코드 ID는 비어 있을 수 없습니다");
		}
		value = value.strip();
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("원본 레코드 ID는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

}
