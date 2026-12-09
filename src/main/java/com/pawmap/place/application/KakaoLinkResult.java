package com.pawmap.place.application;

/**
 * 카카오 장소 연결 실행 결과.
 * @param linked 카카오 장소를 찾아 연결한 장소 수
 * @param notFound 맞는 카카오 장소가 없어 NOT_FOUND 로 기록한 장소 수
 * @param failed 검색·저장에 실패해 UNCHECKED 로 남긴 장소 수
 * @param stoppedEarly 연속 실패로 이번 실행을 도중에 멈췄는지
 * @param skipped 검색을 쓸 수 없거나 이미 실행 중이라 아무것도 하지 않았는지
 */
public record KakaoLinkResult(int linked, int notFound, int failed, boolean stoppedEarly, boolean skipped) {

	static KakaoLinkResult skippedRun() {
		return new KakaoLinkResult(0, 0, 0, false, true);
	}

}
