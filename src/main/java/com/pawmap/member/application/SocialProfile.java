package com.pawmap.member.application;

import com.pawmap.member.domain.SocialProvider;

/**
 * 제공자가 알려 준 사용자 프로필.
 *
 * @param nickname 제공자가 닉네임을 주지 않으면 null
 */
public record SocialProfile(SocialProvider provider, String providerUserId, String nickname) {
}
