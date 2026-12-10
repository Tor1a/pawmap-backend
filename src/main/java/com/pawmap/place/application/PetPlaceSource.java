package com.pawmap.place.application;

import java.time.LocalDate;
import java.util.Map;

import com.pawmap.place.domain.PetDataSource;

/**
 * 반려동물 동반 장소 데이터를 가져오는 출처. 구현은 infrastructure에 둔다.
 */
public interface PetPlaceSource {

	PetDataSource source();

	/** 설정(인증키 등)이 갖춰져 가져오기를 실행할 수 있는지. */
	boolean isAvailable();

	/**
	 * @param knownVerifiedOn 이미 가진 근거의 원본 레코드 ID → 확인일. 바뀌지 않은 레코드의 상세 호출을 건너뛰는 데 쓴다.
	 *        필요 없는 출처는 무시한다.
	 */
	FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn);
}
