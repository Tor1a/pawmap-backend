package com.pawmap.member.domain;

public record MemberId(long value) {

	public MemberId {
		if (value <= 0) {
			throw new IllegalArgumentException("MemberId는 양수여야 합니다: " + value);
		}
	}

}
