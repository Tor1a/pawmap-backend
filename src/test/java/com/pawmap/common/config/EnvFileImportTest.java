package com.pawmap.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * application.properties가 Spring의 실제 활성 프로필에 맞는 .env/.env.&lt;프로필&gt; 파일을 읽는지 검증한다.
 * 실제 비밀값 파일을 건드리지 않도록 pawmap.env-dir로 임시 디렉터리를 가리킨다.
 */
class EnvFileImportTest {

	@Configuration(proxyBeanMethods = false)
	static class EmptyConfig {
	}

	@TempDir
	Path envDir;

	@BeforeEach
	void writeEnvFiles() throws IOException {
		Files.writeString(envDir.resolve(".env.local"), "FROM_LOCAL=yes\nWHICH=local\n");
		Files.writeString(envDir.resolve(".env.dev"), "FROM_DEV=yes\nWHICH=dev\n");
		Files.writeString(envDir.resolve(".env.prod"), "FROM_PROD=yes\nWHICH=prod\n");
	}

	@Test
	void 프로필이_없으면_local_파일을_읽는다() {
		try (var context = run()) {
			Environment env = context.getEnvironment();
			assertThat(env.getProperty("FROM_LOCAL")).isEqualTo("yes");
			assertThat(env.getProperty("FROM_DEV")).isNull();
			assertThat(env.getProperty("FROM_PROD")).isNull();
		}
	}

	@Test
	void local_프로필이면_local_파일을_읽는다() {
		try (var context = run("--spring.profiles.active=local")) {
			assertThat(context.getEnvironment().getProperty("FROM_LOCAL")).isEqualTo("yes");
			assertThat(context.getEnvironment().getProperty("FROM_PROD")).isNull();
		}
	}

	@Test
	void 실행_인자로_준_프로필의_파일을_읽는다() {
		try (var context = run("--spring.profiles.active=prod")) {
			Environment env = context.getEnvironment();
			assertThat(env.getProperty("FROM_PROD")).isEqualTo("yes");
			assertThat(env.getProperty("FROM_LOCAL")).isNull();
		}
	}

	@Test
	void 쉼표로_준_여러_프로필의_파일을_모두_읽는다() {
		try (var context = run("--spring.profiles.active=prod,dev")) {
			Environment env = context.getEnvironment();
			assertThat(env.getProperty("FROM_PROD")).isEqualTo("yes");
			assertThat(env.getProperty("FROM_DEV")).isEqualTo("yes");
			assertThat(env.getProperty("FROM_LOCAL")).isNull();
		}
	}

	@Test
	void 어느_프로필이든_공통_설정은_유지되고_파일의_키가_참조된다() throws IOException {
		Files.writeString(envDir.resolve(".env.prod"), "KCISA_PET_FACILITY_SERVICE_KEY=prod-key\n");
		// build.gradle의 test 태스크가 실제 API 호출을 막으려고 이 키를 빈 값 시스템 프로퍼티로 덮으므로, 이 테스트 동안만 치운다.
		String forced = System.clearProperty("pawmap.kcisa.service-key");
		try (var context = run("--spring.profiles.active=prod")) {
			Environment env = context.getEnvironment();
			assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
			assertThat(env.getProperty("pawmap.kcisa.service-key")).isEqualTo("prod-key");
		}
		finally {
			if (forced != null) {
				System.setProperty("pawmap.kcisa.service-key", forced);
			}
		}
	}

	@Test
	void 파일이_없어도_기동한다() throws IOException {
		Files.delete(envDir.resolve(".env.prod"));
		try (var context = run("--spring.profiles.active=prod")) {
			assertThat(context.getEnvironment().getProperty("WHICH")).isNull();
		}
	}

	@Test
	void 실행_인자가_파일보다_우선한다() {
		try (var context = run("--WHICH=override")) {
			assertThat(context.getEnvironment().getProperty("WHICH")).isEqualTo("override");
		}
	}

	private ConfigurableApplicationContext run(String... extraArgs) {
		SpringApplication app = new SpringApplication(EmptyConfig.class);
		app.setWebApplicationType(WebApplicationType.NONE);
		List<String> args = new ArrayList<>(List.of("--pawmap.env-dir=" + envDir));
		args.addAll(List.of(extraArgs));
		return app.run(args.toArray(String[]::new));
	}
}
