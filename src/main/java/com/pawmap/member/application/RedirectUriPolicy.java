package com.pawmap.member.application;

/**
 * 소셜 로그인 redirectUri 허용 정책.
 */
@FunctionalInterface
public interface RedirectUriPolicy {

	/**
	 * 허용 목록에 정확히 일치할 때만 true.
	 */
	boolean isAllowed(String redirectUri);

}
