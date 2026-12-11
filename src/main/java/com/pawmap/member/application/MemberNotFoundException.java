package com.pawmap.member.application;

import com.pawmap.common.exception.NotFoundException;

public class MemberNotFoundException extends NotFoundException {

	public MemberNotFoundException(long memberId) {
		super("회원을 찾을 수 없습니다: " + memberId);
	}

}
