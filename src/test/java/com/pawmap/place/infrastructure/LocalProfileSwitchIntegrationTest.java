package com.pawmap.place.infrastructure;

import com.pawmap.PawmapBackendApplication;
import com.pawmap.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 DB 를 local 프로필과 기본 프로필로 번갈아 실행해도 앱이 기동하는지, 실제 Flyway 를 거쳐 검증한다.
 * <p>
 * 다른 테스트에 샘플 데이터가 섞이지 않도록 같은 컨테이너 안에 별도 데이터베이스를 만들어 쓴다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LocalProfileSwitchIntegrationTest {

	private static final String DATABASE = "profile_switch";

	@Autowired
	PostgreSQLContainer postgres;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Test
	void local_프로필로_쓴_빈_DB를_기본_프로필로_실행하고_다시_local로_돌아올_수_있다() {
		jdbcTemplate.execute("CREATE DATABASE " + DATABASE);
		try {
			assertThat(startAndCountPlaces("local")).isEqualTo(8); // 빈 DB: Flyway 로 테이블을 만든 뒤 샘플이 들어간다
			assertThat(startAndCountPlaces("")).isEqualTo(8);
			assertThat(startAndCountPlaces("local")).isEqualTo(8);
		}
		finally {
			jdbcTemplate.execute("DROP DATABASE " + DATABASE + " WITH (FORCE)");
		}
	}

	@Test
	void 기본_프로필에서는_샘플이_들어가지_않는다() {
		jdbcTemplate.execute("CREATE DATABASE " + DATABASE);
		try {
			assertThat(startAndCountPlaces("")).isZero();
		}
		finally {
			jdbcTemplate.execute("DROP DATABASE " + DATABASE + " WITH (FORCE)");
		}
	}

	private Integer startAndCountPlaces(String profile) {
		String url = "jdbc:postgresql://%s:%d/%s".formatted(postgres.getHost(), postgres.getMappedPort(5432),
				DATABASE);
		try (var context = new SpringApplicationBuilder(PawmapBackendApplication.class).web(WebApplicationType.NONE)
			.run("--spring.profiles.active=" + profile, "--spring.docker.compose.enabled=false",
					"--spring.datasource.url=" + url, "--spring.datasource.username=" + postgres.getUsername(),
					"--spring.datasource.password=" + postgres.getPassword())) {
			return context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM place", Integer.class);
		}
	}

}
