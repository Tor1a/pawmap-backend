package com.pawmap.report.application;

import com.pawmap.common.exception.NotFoundException;

/**
 * 신고할 수 있는 대상이 없다: 없거나, 숨겼거나, 은퇴했거나, 공공데이터 장소다 (404).
 */
public class ReportTargetNotFoundException extends NotFoundException {

	public ReportTargetNotFoundException(String targetType, long targetId) {
		super("신고할 수 있는 대상이 없습니다: " + targetType + " " + targetId);
	}

}
