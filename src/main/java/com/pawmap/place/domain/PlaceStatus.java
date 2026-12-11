package com.pawmap.place.domain;

/**
 * 장소의 노출 상태. 은퇴·숨김 장소는 검색·상세에 나오지 않는다.
 * <ul>
 * <li>RETIRED: 공공데이터에서 빠진 장소. 지우지 않고 남겨 같은 장소가 돌아오면 되살린다(리뷰 등이 이어지도록).</li>
 * <li>HIDDEN: 신고가 쌓여 숨긴 회원 제보 장소. 가져오기·제보로 되살아나지 않는다(숨김 해제는 DB 직접).</li>
 * </ul>
 */
public enum PlaceStatus {

	ACTIVE, RETIRED, HIDDEN

}
