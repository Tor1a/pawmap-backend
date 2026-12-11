package com.pawmap.place.infrastructure;

import java.util.List;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V8 이 place.status 를 추가하고 import_job.places_deleted 를 places_retired 로 바꾸는지 검증한다. 실제로 커밋한 뒤 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceMigrationV8IntegrationTest {

	private static final String NAME = "V8 마이그레이션 테스트";

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM place WHERE name = ?", NAME);
	}

	@Test
	void 새_장소의_status는_ACTIVE다() {
		Long id = new TransactionTemplate(transactionManager).execute(status -> placeRepository
			.save(Place.register(new PlaceName(NAME), PlaceCategory.CAFE, null, new Location(37.5665, 126.9780), false,
					List.of(PlaceFixtures.evidence(PetType.DOG))))
			.id()
			.orElseThrow()
			.value());

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM place WHERE id = ?", String.class, id))
			.isEqualTo("ACTIVE");
	}

	@Test
	void status_CHECK는_모르는_값을_거부한다() {
		Long id = new TransactionTemplate(transactionManager).execute(status -> placeRepository
			.save(Place.register(new PlaceName(NAME), PlaceCategory.CAFE, null, new Location(37.5665, 126.9780), false,
					List.of(PlaceFixtures.evidence(PetType.DOG))))
			.id()
			.orElseThrow()
			.value());

		assertThatThrownBy(() -> jdbcTemplate.update("UPDATE place SET status = 'GONE' WHERE id = ?", id))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void import_job은_places_retired_컬럼을_가진다() {
		Integer count = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM information_schema.columns
				WHERE table_name = 'import_job' AND column_name = 'places_retired'
				""", Integer.class);
		Integer old = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM information_schema.columns
				WHERE table_name = 'import_job' AND column_name = 'places_deleted'
				""", Integer.class);

		assertThat(count).isEqualTo(1);
		assertThat(old).isZero();
	}

}
