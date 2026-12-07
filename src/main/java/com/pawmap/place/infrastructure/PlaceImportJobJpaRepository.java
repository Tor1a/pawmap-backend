package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Optional;

import com.pawmap.place.domain.ImportStatus;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceImportJob;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface PlaceImportJobJpaRepository extends JpaRepository<PlaceImportJob, Long> {

	List<PlaceImportJob> findBySourceAndStatus(PetDataSource source, ImportStatus status);

	/**
	 * {@link PlaceImportJob#isRemovalReference()} 와 같은 조건(SUCCEEDED, 제거를 건너뛰지 않음, 가져온 레코드 &gt; 0, 실패 0,
	 * 값이 깨진 행 0)의 가장 최근 작업.
	 */
	@Query("""
			SELECT j FROM PlaceImportJob j
			WHERE j.source = :source
			  AND j.status = com.pawmap.place.domain.ImportStatus.SUCCEEDED
			  AND j.removalSkipped = false
			  AND j.counts.fetched > 0
			  AND j.counts.failed = 0
			  AND j.counts.invalid = 0
			ORDER BY j.finishedAt DESC, j.id DESC
			LIMIT 1
			""")
	Optional<PlaceImportJob> findLatestRemovalReference(PetDataSource source);

}
