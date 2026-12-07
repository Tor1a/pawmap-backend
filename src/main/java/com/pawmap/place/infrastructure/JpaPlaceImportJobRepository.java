package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Optional;

import com.pawmap.place.domain.ImportStatus;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceImportJob;
import com.pawmap.place.domain.PlaceImportJobRepository;

import org.springframework.stereotype.Repository;

@Repository
class JpaPlaceImportJobRepository implements PlaceImportJobRepository {

	private final PlaceImportJobJpaRepository jpaRepository;

	JpaPlaceImportJobRepository(PlaceImportJobJpaRepository jpaRepository) {
		this.jpaRepository = jpaRepository;
	}

	@Override
	public PlaceImportJob save(PlaceImportJob job) {
		return jpaRepository.save(job);
	}

	@Override
	public Optional<PlaceImportJob> findById(long id) {
		return jpaRepository.findById(id);
	}

	@Override
	public List<PlaceImportJob> findRunning(PetDataSource source) {
		return jpaRepository.findBySourceAndStatus(source, ImportStatus.RUNNING);
	}

	@Override
	public Optional<PlaceImportJob> findLatestRemovalReference(PetDataSource source) {
		// PlaceImportJob.isRemovalReference 와 같은 조건이다
		return jpaRepository.findLatestRemovalReference(source);
	}

	@Override
	public void flush() {
		jpaRepository.flush();
	}

}
