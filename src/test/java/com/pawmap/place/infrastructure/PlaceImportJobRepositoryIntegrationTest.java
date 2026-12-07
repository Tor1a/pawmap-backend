package com.pawmap.place.infrastructure;

import java.time.Instant;
import java.util.function.Function;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.ImportCounts;
import com.pawmap.place.domain.ImportJobFixtures;
import com.pawmap.place.domain.ImportStatus;
import com.pawmap.place.domain.ImportTrigger;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceImportJob;
import com.pawmap.place.domain.PlaceImportJobRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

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
 * 같은 출처의 RUNNING 작업이 하나뿐이라는 부분 유니크 인덱스는 실제로 커밋해야 확인할 수 있다. {@code @Transactional}
 * 없이 커밋한 뒤 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceImportJobRepositoryIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");

	@Autowired
	PlaceImportJobRepository repository;

	@Autowired
	EntityManager entityManager;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM import_job");
	}

	@Test
	void 작업을_저장하고_다시_읽는다() {
		long id = inTransaction(() -> {
			PlaceImportJob job = PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.STARTUP, NOW);
			job.succeed(new ImportCounts(100, 90, 50, 10, 20, 3, 2, 5, 1), true, NOW.plusSeconds(10));
			return repository.save(job).id().orElseThrow();
		});
		long failedId = inTransaction(() -> {
			PlaceImportJob job = PlaceImportJob.start(PetDataSource.KTO, ImportTrigger.SCHEDULED, NOW);
			job.fail("연결 실패", NOW.plusSeconds(1));
			return repository.save(job).id().orElseThrow();
		});

		inTransaction(() -> {
			PlaceImportJob found = repository.findById(id).orElseThrow();
			assertThat(found.source()).isEqualTo(PetDataSource.KCISA);
			assertThat(found.trigger()).isEqualTo(ImportTrigger.STARTUP);
			assertThat(found.status()).isEqualTo(ImportStatus.SUCCEEDED);
			assertThat(found.startedAt()).isEqualTo(NOW);
			assertThat(found.finishedAt()).contains(NOW.plusSeconds(10));
			assertThat(found.counts()).isEqualTo(new ImportCounts(100, 90, 50, 10, 20, 3, 2, 5, 1));
			assertThat(found.removalSkipped()).isTrue();
			assertThat(found.failureReason()).isEmpty();

			PlaceImportJob failed = repository.findById(failedId).orElseThrow();
			assertThat(failed.status()).isEqualTo(ImportStatus.FAILED);
			assertThat(failed.failureReason()).contains("연결 실패");
			return null;
		});
		assertThat(inTransaction(() -> repository.findById(failedId + 1000))).isEmpty();
	}

	@Test
	void 같은_출처의_RUNNING은_하나뿐이다() {
		inTransaction(() -> repository.save(PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW)));

		assertThatThrownBy(() -> inTransaction(() -> {
			repository.save(PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.STARTUP, NOW));
			repository.flush();
			return null;
		})).isInstanceOf(DataIntegrityViolationException.class);

		// 다른 출처는 동시에 RUNNING 일 수 있다
		inTransaction(() -> repository.save(PlaceImportJob.start(PetDataSource.KTO, ImportTrigger.SCHEDULED, NOW)));
		assertThat(inTransaction(() -> repository.findRunning(PetDataSource.KTO))).hasSize(1);
	}

	@Test
	void 끝난_작업은_여러_개_있을_수_있다() {
		for (int i = 0; i < 2; i++) {
			inTransaction(() -> {
				PlaceImportJob job = PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW);
				job.succeed(ImportCounts.zero(), false, NOW);
				return repository.save(job);
			});
		}
		inTransaction(() -> repository.save(PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW)));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM import_job", Integer.class)).isEqualTo(3);
	}

	@Test
	void 실행_중_작업을_찾는다() {
		inTransaction(() -> {
			PlaceImportJob done = PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW);
			done.fail("x", NOW);
			repository.save(done);
			return repository.save(PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.STARTUP, NOW));
		});

		var running = inTransaction(() -> repository.findRunning(PetDataSource.KCISA)
			.stream()
			.map(j -> j.trigger())
			.toList());

		assertThat(running).containsExactly(ImportTrigger.STARTUP);
		assertThat(inTransaction(() -> repository.findRunning(PetDataSource.KTO))).isEmpty();
	}

	@Test
	void 가장_최근에_끝난_제거_기준_작업을_찾는다() {
		long older = saveSucceeded(PetDataSource.KCISA, 4, false, NOW.plusSeconds(10));
		long latest = saveSucceeded(PetDataSource.KCISA, 6, false, NOW.plusSeconds(20));
		// 종료 시각이 같으면 id 가 큰 쪽
		long sameFinishLater = saveSucceeded(PetDataSource.KCISA, 7, false, NOW.plusSeconds(20));
		// 기준이 아닌 작업: 더 나중에 끝났어도 건너뛴다
		saveSucceeded(PetDataSource.KCISA, 2, true, NOW.plusSeconds(30));
		saveSucceeded(PetDataSource.KCISA, 0, false, NOW.plusSeconds(40));
		inTransaction(() -> {
			PlaceImportJob failed = PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW);
			failed.fail("x", NOW.plusSeconds(50));
			repository.save(failed);
			return repository.save(PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW));
		});
		saveSucceeded(PetDataSource.KTO, 99, false, NOW.plusSeconds(60));

		assertThat(older).isLessThan(latest);
		assertThat(inTransaction(() -> repository.findLatestRemovalReference(PetDataSource.KCISA)
			.map(job -> job.id().orElseThrow())))
			.contains(sameFinishLater);
		assertThat(inTransaction(() -> repository.findLatestRemovalReference(PetDataSource.KTO)
			.map(job -> job.counts().fetched())))
			.contains(99);
	}

	@Test
	void 제거_기준_작업이_없으면_비어_있다() {
		saveSucceeded(PetDataSource.KCISA, 4, true, NOW);
		saveSucceeded(PetDataSource.KCISA, 0, false, NOW);

		assertThat(inTransaction(() -> repository.findLatestRemovalReference(PetDataSource.KCISA))).isEmpty();
	}

	/**
	 * 쿼리 조건이 {@link PlaceImportJob#isRemovalReference()} 와 같은지 같은 표({@link ImportJobFixtures})로 확인한다. 앞서
	 * 끝난 정상 완료 작업(8건)을 두고 각 경우의 작업을 더 나중에 끝낸다. 기준이 아닌 작업은 건너뛰고 앞의 8건 작업을 찾아야
	 * 한다.
	 */
	@ParameterizedTest(name = "{0} → 기준={2}")
	@MethodSource("com.pawmap.place.domain.ImportJobFixtures#removalReferenceCases")
	void 제거_기준_조회는_도메인_판정과_같은_작업을_고른다(String name, Function<Instant, PlaceImportJob> jobAt,
			boolean reference) {
		long earlierClean = saveSucceeded(PetDataSource.KCISA, 8, false, NOW.plusSeconds(10));
		PlaceImportJob job = jobAt.apply(NOW.plusSeconds(20));
		assertThat(job.isRemovalReference()).isEqualTo(reference);
		long caseId = inTransaction(() -> repository.save(job).id().orElseThrow());

		Long found = inTransaction(() -> repository.findLatestRemovalReference(PetDataSource.KCISA)
			.map(j -> j.id().orElseThrow())
			.orElseThrow());

		assertThat(found).isEqualTo(reference ? caseId : earlierClean);
	}

	private long saveSucceeded(PetDataSource source, int fetched, boolean removalSkipped, Instant finishedAt) {
		return inTransaction(() -> {
			PlaceImportJob job = PlaceImportJob.start(source, ImportTrigger.SCHEDULED, NOW);
			job.succeed(new ImportCounts(fetched, fetched, 0, 0, 0, 0, 0, 0, 0), removalSkipped, finishedAt);
			return repository.save(job).id().orElseThrow();
		});
	}

	private <T> T inTransaction(java.util.function.Supplier<T> work) {
		return new TransactionTemplate(transactionManager).execute(status -> work.get());
	}

}
