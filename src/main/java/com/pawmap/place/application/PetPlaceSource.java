package com.pawmap.place.application;

import com.pawmap.place.domain.PetDataSource;

/**
 * 반려동물 동반 장소 데이터를 가져오는 출처. 구현은 infrastructure에 둔다.
 */
public interface PetPlaceSource {

	PetDataSource source();

	/** 설정(인증키 등)이 갖춰져 가져오기를 실행할 수 있는지. */
	boolean isAvailable();

	FetchedPlaces fetch();
}
