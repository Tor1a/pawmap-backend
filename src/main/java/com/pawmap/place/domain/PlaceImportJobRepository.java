package com.pawmap.place.domain;

import java.util.List;
import java.util.Optional;

public interface PlaceImportJobRepository {

	PlaceImportJob save(PlaceImportJob job);

	Optional<PlaceImportJob> findById(long id);

	/**
	 * 해당 출처에서 아직 끝나지 않은(RUNNING) 작업.
	 */
	List<PlaceImportJob> findRunning(PetDataSource source);

	/**
	 * 해당 출처에서 가장 최근에 끝난 제거 기준 작업({@link PlaceImportJob#isRemovalReference()}). 종료 시각, 같으면 id 가
	 * 큰 순이다.
	 */
	Optional<PlaceImportJob> findLatestRemovalReference(PetDataSource source);

	/**
	 * 변경을 DB 에 즉시 반영한다. 같은 출처의 RUNNING 중복 같은 제약 위반을 이 시점에 알 수 있다.
	 */
	void flush();

}
