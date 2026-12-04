package com.pawmap.place.infrastructure;

import com.pawmap.TestcontainersConfiguration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V1 에 데이터가 있는 DB 를 V2 로 올리면 근거 없는 기존 장소가 남지 않는지 검증한다.
 * <p>
 * 다른 테스트의 DB(이미 최신 버전)와 섞이지 않도록 같은 컨테이너 안에 별도 데이터베이스를 만들어 쓴다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceMigrationV2IntegrationTest {

	private static final String DATABASE = "migration_v2";

	@Autowired
	PostgreSQLContainer postgres;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Test
	void V1의_근거_없는_장소는_V2에서_지워지고_새_장소는_정상_저장된다() {
		jdbcTemplate.execute("CREATE DATABASE " + DATABASE);
		try {
			var dataSource = new DriverManagerDataSource("jdbc:postgresql://%s:%d/%s".formatted(postgres.getHost(),
					postgres.getMappedPort(5432), DATABASE), postgres.getUsername(), postgres.getPassword());
			var db = new JdbcTemplate(dataSource);
			migrate(dataSource, "1");
			Long oldId = db.queryForObject("""
					INSERT INTO place (name, category, latitude, longitude) VALUES ('옛 샘플', 'CAFE', 37.5, 127.0)
					RETURNING id
					""", Long.class);
			db.update("INSERT INTO place_allowed_pet (place_id, pet_type) VALUES (?, 'DOG')", oldId);

			migrate(dataSource, "latest");

			assertThat(db.queryForObject("SELECT count(*) FROM place", Integer.class)).isZero();
			assertThat(db.queryForObject("SELECT count(*) FROM place_allowed_pet", Integer.class)).isZero();
			// id 시퀀스는 되돌리지 않는다 (지운 장소의 id 를 재사용하지 않는다)
			assertThat(db.queryForObject("""
					INSERT INTO place (name, category, latitude, longitude) VALUES ('새 장소', 'CULTURE', 37.5, 127.0)
					RETURNING id
					""", Long.class)).isGreaterThan(oldId);
		}
		finally {
			jdbcTemplate.execute("DROP DATABASE " + DATABASE + " WITH (FORCE)");
		}
	}

	private static void migrate(DriverManagerDataSource dataSource, String target) {
		Flyway.configure().dataSource(dataSource).target(target).load().migrate();
	}

}
