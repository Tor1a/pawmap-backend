package com.pawmap.place.domain;

/**
 * 가져오기 작업을 시작한 계기.
 */
public enum ImportTrigger {

	/** 정해진 주기에 따른 실행 */
	SCHEDULED,

	/** 애플리케이션 기동 시 실행 */
	STARTUP

}
