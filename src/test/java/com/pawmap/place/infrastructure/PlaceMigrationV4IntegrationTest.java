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
 * V3 에 장소가 있는 DB 를 V4 로 올리면 기존 장소가 모두 카카오 장소 미확인(UNCHECKED) 상태가 되는지 검증한다.
 * <p>
 * 다른 테스트의 DB(이미 최신 버전)와 섞이지 않도록 같은 컨테이너 안에 별도 데이터베이스를 만들어 쓴다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceMigrationV4IntegrationTest {

	private static final String DATABASE = "migration_v4";

	@Autowired
	PostgreSQLContainer postgres;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Test
	void V3의_기존_장소는_V4에서_카카오_장소_미확인_상태가_된다() {
		jdbcTemplate.execute("CREATE DATABASE " + DATABASE);
		try {
			var dataSource = new DriverManagerDataSource("jdbc:postgresql://%s:%d/%s".formatted(postgres.getHost(),
					postgres.getMappedPort(5432), DATABASE), postgres.getUsername(), postgres.getPassword());
			var db = new JdbcTemplate(dataSource);
			migrate(dataSource, "3");
			Long placeId = db.queryForObject("""
					INSERT INTO place (name, category, latitude, longitude) VALUES ('기존 장소', 'CAFE', 37.5, 127.0)
					RETURNING id
					""", Long.class);

			migrate(dataSource, "latest");

			var row = db.queryForMap(
					"SELECT kakao_link_status, kakao_place_id, kakao_checked_at FROM place WHERE id = ?", placeId);
			assertThat(row.get("kakao_link_status")).isEqualTo("UNCHECKED");
			assertThat(row.get("kakao_place_id")).isNull();
			assertThat(row.get("kakao_checked_at")).isNull();
		}
		finally {
			jdbcTemplate.execute("DROP DATABASE " + DATABASE + " WITH (FORCE)");
		}
	}

	private static void migrate(DriverManagerDataSource dataSource, String target) {
		Flyway.configure().dataSource(dataSource).target(target).load().migrate();
	}

}
