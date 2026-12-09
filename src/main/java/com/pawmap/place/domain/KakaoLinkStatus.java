package com.pawmap.place.domain;

/**
 * 장소를 카카오 장소와 연결했는지.
 */
public enum KakaoLinkStatus {

	/** 아직 카카오에서 찾아보지 않았다 */
	UNCHECKED,

	/** 카카오 장소를 찾아 연결했다 */
	LINKED,

	/** 찾아봤지만 맞는 카카오 장소가 없었다. 다시 찾지 않는다 */
	NOT_FOUND

}
