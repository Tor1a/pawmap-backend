package com.pawmap.place.infrastructure;

import java.time.Instant;
import java.util.List;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.ImportTrigger;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceImportJob;
import com.pawmap.place.domain.PlaceImportJobRepository;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V6 이 출처 CHECK 제약에 MFDS 를 허용하는지 검증한다. 실제로 커밋한 뒤 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceMigrationV6IntegrationTest {

	private static final String RECORD_ID = "mfds-v6-record";

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	PlaceImportJobRepository importJobRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM place WHERE name = 'MFDS 마이그레이션 테스트'");
		jdbcTemplate.update("DELETE FROM import_job");
	}

	@Test
	void mfdsEvidenceCanBeSaved() {
		var tx = new TransactionTemplate(transactionManager);
		tx.executeWithoutResult(status -> placeRepository.save(Place.register(new PlaceName("MFDS 마이그레이션 테스트"),
				PlaceCategory.RESTAURANT, null, new Location(37.5665, 126.9780), false,
				List.of(PlaceFixtures.evidence(PetDataSource.MFDS, RECORD_ID, PetType.DOG)))));

		tx.executeWithoutResult(status -> {
			Place found = placeRepository
				.findBySourceRecord(PetDataSource.MFDS, new com.pawmap.place.domain.SourceRecordId(RECORD_ID))
				.orElseThrow();
			assertThat(found.petPolicies()).singleElement()
				.satisfies(p -> assertThat(p.source()).isEqualTo(PetDataSource.MFDS));
		});
	}

	@Test
	void mfdsImportJobCanBeSaved() {
		var tx = new TransactionTemplate(transactionManager);
		Long id = tx.execute(status -> importJobRepository
			.save(PlaceImportJob.start(PetDataSource.MFDS, ImportTrigger.SCHEDULED, Instant.parse("2026-12-10T03:00:00Z")))
			.id()
			.orElseThrow());

		assertThat(jdbcTemplate.queryForObject("SELECT source FROM import_job WHERE id = ?", String.class, id))
			.isEqualTo("MFDS");
	}

}
