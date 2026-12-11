package com.pawmap.member.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * 소셜 제공자 계정. (제공자, 제공자 내 사용자 ID) 쌍이 회원을 식별한다.
 */
@Embeddable
public record SocialAccount(
		@Enumerated(EnumType.STRING) @Column(name = "provider", nullable = false, length = 16) SocialProvider provider,
		@Column(name = "provider_user_id", nullable = false, length = MAX_LENGTH) String providerUserId) {

	public static final int MAX_LENGTH = 64;

	public SocialAccount {
		if (provider == null) {
			throw new IllegalArgumentException("소셜 제공자는 비어 있을 수 없습니다");
		}
		if (providerUserId == null || providerUserId.isBlank()) {
			throw new IllegalArgumentException("제공자 사용자 ID는 비어 있을 수 없습니다");
		}
		if (providerUserId.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("제공자 사용자 ID는 " + MAX_LENGTH + "자 이하여야 합니다");
		}
	}

}
