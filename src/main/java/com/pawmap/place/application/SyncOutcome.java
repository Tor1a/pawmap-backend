package com.pawmap.place.application;

/**
 * 출처 레코드 하나를 장소에 반영한 결과.
 */
public enum SyncOutcome {

	/** 새 장소로 등록했다 */
	REGISTERED,

	/** 다른 출처의 같은 장소에 근거로 합쳤다 */
	MERGED,

	/** 이미 있던 근거를 새 내용으로 바꿨다 */
	UPDATED,

	/** 원본에서 사라져 근거를 제거했다 */
	EVIDENCE_REMOVED,

	/** 원본에서 사라져 마지막 근거가 없어진 장소를 삭제했다 */
	PLACE_DELETED,

	/** 제거할 근거가 이미 없었다 */
	NOT_FOUND

}
