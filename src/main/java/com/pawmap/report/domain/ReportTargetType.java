package com.pawmap.report.domain;

/**
 * 신고 대상 종류. 장소는 회원 제보 장소만 받는다(공공데이터 장소는 신고 대상이 아니다 — 대상 확인은 애플리케이션이 한다).
 */
public enum ReportTargetType {

	PLACE, REVIEW

}
