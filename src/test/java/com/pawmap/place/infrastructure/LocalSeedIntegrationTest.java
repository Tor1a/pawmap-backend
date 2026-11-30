package com.pawmap.place.infrastructure;

import java.util.List;

import javax.sql.DataSource;

import com.pawmap.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 로컬 샘플 데이터(db/local)가 기존 장소를 건드리지 않는지 검증한다. 각 테스트는 롤백된다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class LocalSeedIntegrationTest {

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	DataSource dataSource;

	@Test
	void 샘플과_같은_id를_쓰는_기존_장소에는_허용_반려동물을_추가하지_않는다() {
		jdbcTemplate.update("""
				INSERT INTO place (id, name, category, latitude, longitude) VALUES (2, '기존 장소', 'PARK', 37.0, 127.0)
				""");
		jdbcTemplate.update("INSERT INTO place_allowed_pet (place_id, pet_type) VALUES (2, 'DOG')");

		runSeed();
		runSeed(); // 반복 실행해도 같은 결과

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM place WHERE id = 2", String.class))
			.isEqualTo("기존 장소");
		assertThat(petsOf(2)).containsExactly("DOG"); // 샘플의 CAT 이 붙지 않아야 한다
		assertThat(petsOf(5)).containsExactly("CAT", "DOG"); // 새로 들어간 샘플은 정상
	}

	@Test
	void id와_이름이_모두_샘플과_같은_기존_장소에도_허용_반려동물을_추가하지_않는다() {
		jdbcTemplate.update("""
				INSERT INTO place (id, name, category, latitude, longitude)
				VALUES (2, '냥이와 브런치', 'RESTAURANT', 37.0, 127.0)
				""");
		jdbcTemplate.update("INSERT INTO place_allowed_pet (place_id, pet_type) VALUES (2, 'DOG')");

		runSeed();
		runSeed();

		assertThat(petsOf(2)).containsExactly("DOG");
		assertThat(petsOf(5)).containsExactly("CAT", "DOG");
	}

	@Test
	void 시퀀스가_최대_id보다_앞서_있으면_뒤로_되돌리지_않는다() {
		runSeed();
		jdbcTemplate.queryForObject("SELECT setval(pg_get_serial_sequence('place', 'id'), 1000)", Long.class);

		runSeed();

		assertThat(nextPlaceId()).isEqualTo(1001);
	}

	@Test
	void 시퀀스가_최대_id보다_뒤에_있으면_앞으로_옮긴다() {
		jdbcTemplate.queryForObject("SELECT setval(pg_get_serial_sequence('place', 'id'), 1, false)", Long.class);

		runSeed();

		assertThat(nextPlaceId()).isEqualTo(9); // 샘플 id 는 1 ~ 8
	}

	private Long nextPlaceId() {
		return jdbcTemplate.queryForObject("SELECT nextval(pg_get_serial_sequence('place', 'id'))", Long.class);
	}

	private void runSeed() {
		ScriptUtils.executeSqlScript(DataSourceUtils.getConnection(dataSource),
				new ClassPathResource("db/local/seed_sample_places.sql"));
	}

	private List<String> petsOf(long placeId) {
		return jdbcTemplate.queryForList(
				"SELECT pet_type FROM place_allowed_pet WHERE place_id = ? ORDER BY pet_type", String.class, placeId);
	}

}
