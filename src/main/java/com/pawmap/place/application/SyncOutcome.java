package com.pawmap.place.application;

/**
 * 출처 레코드 하나를 장소에 반영한 결과.
 */
public enum SyncOutcome {

	/** 새 장소로 등록했다 */
	REGISTERED,

	/** 기존 장소에 근거로 합쳤다. 은퇴한 장소를 되살린 경우도 여기에 센다 */
	MERGED,

	/** 이미 있던 근거를 새 내용으로 바꿨다 */
	UPDATED,

	/** 원본에서 사라져 근거를 제거했다 */
	EVIDENCE_REMOVED,

	/** 원본에서 사라져 마지막 근거가 없어진 장소를 은퇴시켰다 (장소와 남은 근거는 지우지 않는다) */
	PLACE_RETIRED,

	/** 제거할 근거가 이미 없었다 */
	NOT_FOUND

}
