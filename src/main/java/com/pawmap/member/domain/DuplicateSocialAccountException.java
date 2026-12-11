package com.pawmap.member.domain;

/**
 * 같은 소셜 계정으로 이미 가입한 회원이 있어 저장할 수 없다 (소셜 계정 유일 불변식). 동시 가입 경쟁에서 난다.
 */
public class DuplicateSocialAccountException extends RuntimeException {

	public DuplicateSocialAccountException(SocialProvider provider) {
		super(provider + " 계정으로 이미 가입한 회원이 있습니다");
	}

}
