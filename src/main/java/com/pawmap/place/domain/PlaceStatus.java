package com.pawmap.place.domain;

/**
 * 장소의 노출 상태. 공공데이터에서 빠진 장소는 지우지 않고 은퇴시킨다(리뷰 등이 이어지도록).
 */
public enum PlaceStatus {

	ACTIVE, RETIRED

}
