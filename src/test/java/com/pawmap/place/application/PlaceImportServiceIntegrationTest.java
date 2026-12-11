package com.pawmap.place.application;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.ImportCounts;
import com.pawmap.place.domain.ImportTrigger;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceImportJob;
import com.pawmap.place.domain.PlaceImportJobRepository;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;
import com.pawmap.place.domain.SourceRecordId;
import com.pawmap.place.infrastructure.kto.KtoApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 가져오기 유스케이스 검증. 행마다 트랜잭션이 실제로 커밋되어야 하므로 {@code @Transactional} 없이 실행하고 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceImportServiceIntegrationTest {

	private static final LocalDate VERIFIED_ON = LocalDate.of(2024, 5, 1);

	/** 남이섬 근처 */
	private static final Location NAMI = new Location(37.7913, 127.5258);

	@Autowired
	PlaceImportService importService;

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@MockitoSpyBean
	PlaceEvidenceSync placeEvidenceSync;

	@MockitoSpyBean
	PlaceImportJobs jobs;

	@MockitoSpyBean
	PlaceImportJobRepository jobRepository;

	/** 스프링 빈인 실제 출처 (KcisaApiSource) */
	@MockitoSpyBean(name = "kcisaApiSource")
	PetPlaceSource kcisaSource;

	/** 스프링 빈인 실제 KTO 출처 (KtoApiSource) */
	@MockitoSpyBean(name = "ktoApiSource")
	PetPlaceSource ktoSource;

	@BeforeEach
	@AfterEach
	void cleanUp() {
		importService.runningCheckInterval = PlaceImportService.RUNNING_CHECK_INTERVAL;
		jdbcTemplate.update("DELETE FROM place");
		jdbcTemplate.update("DELETE FROM import_job");
	}

	@Test
	void 처음_가져오면_모두_등록한다() {
		FakeSource source = FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)));

		ImportJobResult result = importService.importFrom(source, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.source()).isEqualTo("KCISA");
		assertThat(result.counts()).isEqualTo(new ImportCounts(2, 2, 2, 0, 0, 0, 0, 0, 0));
		assertThat(result.removalSkipped()).isFalse();
		assertThat(result.failureReason()).isNull();
		assertThat(placeCount()).isEqualTo(2);
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KCISA", "KCISA");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class,
				result.id()))
			.isEqualTo("SUCCEEDED");
	}

	@Test
	void 다시_가져오면_근거를_갱신한다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0), "목줄 착용")),
				ImportTrigger.SCHEDULED);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0), "목줄과 배변봉투 지참")),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().updated()).isEqualTo(1);
		assertThat(result.counts().registered()).isZero();
		assertThat(placeCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT conditions FROM place_pet_evidence WHERE source = 'KCISA' AND source_record_id = 'a'",
				String.class))
			.isEqualTo("목줄과 배변봉투 지참");
	}

	@Test
	void 다른_출처의_같은_장소에_합친다() {
		saveKtoPlace("남이섬", NAMI);
		Location fiftyMetersNorth = new Location(NAMI.lat() + 0.00045, NAMI.lng());

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("nami", "남이섬", fiftyMetersNorth)), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().merged()).isEqualTo(1);
		assertThat(result.counts().registered()).isZero();
		assertThat(placeCount()).isEqualTo(1);
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KTO", "KCISA");
	}

	@Test
	void mfdsSourceMergesWithExistingPlace() {
		importService.importFrom(FakeSource.returning(kcisa("cafe", "멍멍카페", NAMI)), ImportTrigger.SCHEDULED);
		Location fiftyMetersNorth = new Location(NAMI.lat() + 0.00045, NAMI.lng());
		ImportedPlace mfds = new ImportedPlace(new PlaceName("멍멍카페"), PlaceCategory.CAFE, null, fiftyMetersNorth,
				false, PetPolicyEvidence.of(PetDataSource.MFDS, new SourceRecordId("멍멍카페|강원특별자치도 춘천시 남산면"),
						Set.of(PetType.DOG, PetType.CAT), AccompanyScope.UNKNOWN, null, null, null, VERIFIED_ON));

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(mfds).as(PetDataSource.MFDS), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.source()).isEqualTo("MFDS");
		assertThat(result.counts().merged()).isEqualTo(1);
		assertThat(placeCount()).isEqualTo(1);
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KCISA", "MFDS");
		assertThat(jdbcTemplate.queryForList("""
				SELECT p.pet_type FROM place_pet_evidence_pet p
				JOIN place_pet_evidence e ON e.id = p.evidence_id
				WHERE e.source = 'MFDS'""", String.class)).containsExactlyInAnyOrder("DOG", "CAT");
	}

	/**
	 * MfdsApiSource 가 조회를 일찍 멈춘 실행의 모양: 알던 레코드는 봤음, 조회 못 한 새 레코드는 제외(깨진 행 0).
	 * 알던 근거는 남고, 원본에서 사라진 근거는 그대로 지워진다 (조회 중단이 제거를 막지 않는다).
	 */
	@Test
	void mfdsEarlyStopKeepsKnownEvidenceAndDoesNotBlockRemoval() {
		importService.importFrom(FakeSource
			.returning(mfds("a|주소", "알파식당", at(0)), mfds("b|주소", "베타식당", at(1)), mfds("gone|주소", "감마식당", at(2)))
			.as(PetDataSource.MFDS), ImportTrigger.SCHEDULED);

		ImportJobResult result = importService
			.importFrom(FakeSource.of(() -> new FetchedPlaces(List.of(), Set.of("a|주소", "b|주소"), 8, 6, 0))
				.as(PetDataSource.MFDS), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.removalSkipped()).isFalse();
		assertThat(result.counts().invalid()).isZero();
		assertThat(activeRecordIds(PetDataSource.MFDS)).containsExactlyInAnyOrder("a|주소", "b|주소");
	}

	private static ImportedPlace mfds(String recordId, String name, Location location) {
		return new ImportedPlace(new PlaceName(name), PlaceCategory.RESTAURANT, null, location, false,
				PetPolicyEvidence.of(PetDataSource.MFDS, new SourceRecordId(recordId), Set.of(PetType.DOG, PetType.CAT),
						AccompanyScope.UNKNOWN, null, null, null, VERIFIED_ON));
	}

	@Test
	void 같은_출처끼리는_합치지_않는다() {
		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("nami", "남이섬", NAMI), kcisa("museum", "남이섬노래박물관", NAMI)),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().registered()).isEqualTo(2);
		assertThat(result.counts().merged()).isZero();
		assertThat(placeCount()).isEqualTo(2);
	}

	@Test
	void 원본에서_사라진_행의_근거를_지운다() {
		long ktoPlaceId = saveKtoPlace("감마미술관", at(2));
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		assertThat(evidenceCount(ktoPlaceId)).isEqualTo(2);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().evidenceRemoved()).isEqualTo(1);
		assertThat(result.counts().placesRetired()).isZero();
		assertThat(result.removalSkipped()).isFalse();
		assertThat(placeCount()).isEqualTo(3);
		assertThat(evidenceCount(ktoPlaceId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT source FROM place_pet_evidence WHERE place_id = ?",
				String.class, ktoPlaceId))
			.isEqualTo("KTO");
	}

	@Test
	void 이름이나_주소가_바뀐_레코드는_다른_출처와_합쳐진_장소에_다시_합친다() {
		long ktoPlaceId = saveKtoPlace("남이섬", NAMI);
		importService.importFrom(FakeSource.returning(kcisa("남이섬|old addr", "남이섬", NAMI),
				kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED);
		assertThat(evidenceCount(ktoPlaceId)).isEqualTo(2);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("남이섬|new addr", "남이섬", NAMI), kcisa("a", "알파카페", at(0)),
					kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(3, 3, 0, 1, 2, 1, 0, 0, 0));
		assertThat(result.removalSkipped()).isFalse();
		assertThat(placeCount()).isEqualTo(3);
		assertThat(jdbcTemplate.queryForList(
				"SELECT source || ':' || source_record_id FROM place_pet_evidence WHERE place_id = ?", String.class,
				ktoPlaceId))
			.containsExactlyInAnyOrder("KTO:kto-남이섬", "KCISA:남이섬|new addr");
	}

	@Test
	void 이름이나_주소가_바뀐_레코드는_이_출처만의_장소에_합쳐_장소_id를_유지한다() {
		importService.importFrom(FakeSource.returning(kcisa("A|old addr", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1)), kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("A|old addr");

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("A|new addr", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(3, 3, 0, 1, 2, 1, 0, 0, 0));
		assertThat(result.removalSkipped()).isFalse();
		assertThat(placeCount()).isEqualTo(3);
		assertThat(jdbcTemplate.queryForList(
				"SELECT source || ':' || source_record_id FROM place_pet_evidence WHERE place_id = ?", String.class,
				placeId))
			.containsExactly("KCISA:A|new addr");
	}

	@Test
	void 이름이_바뀐_레코드의_새_행_반영이_실패하면_옛_장소를_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("A|old addr", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1)), kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("A|old addr");
		doThrow(new RuntimeException("행 처리 실패")).when(placeEvidenceSync)
			.sync(argThat(p -> p != null && "A|new addr".equals(p.evidence().sourceRecordId().value())), any(), any());

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("A|new addr", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.removalSkipped()).isTrue();
		assertThat(result.counts()).isEqualTo(new ImportCounts(3, 3, 0, 0, 2, 0, 0, 0, 1));
		verify(placeEvidenceSync, never()).remove(any(), any());
		assertThat(placeCount()).isEqualTo(3);
		assertThat(jdbcTemplate.queryForList(
				"SELECT source || ':' || source_record_id FROM place_pet_evidence WHERE place_id = ?", String.class,
				placeId))
			.containsExactly("KCISA:A|old addr");
		assertThat(jdbcTemplate.queryForObject("SELECT removal_skipped FROM import_job WHERE id = ?",
				Boolean.class, result.id()))
			.isTrue();
	}

	@Test
	void 제거할_근거가_이미_없으면_NOT_FOUND다() {
		assertThat(placeEvidenceSync.remove(PetDataSource.KCISA, new SourceRecordId("없는레코드")))
			.isEqualTo(SyncOutcome.NOT_FOUND);
	}

	@Test
	void 서버가_멈추면_실행_중인_작업을_실패로_정리한다() throws Exception {
		CountDownLatch fetching = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		FakeSource blocking = FakeSource.of(() -> {
			fetching.countDown();
			try {
				release.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return new FetchedPlaces(List.of(kcisa("a", "알파카페", at(0))), Set.of("a"), 1, 0, 0);
		});
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<Optional<ImportJobResult>> running = executor
				.submit(() -> importService.importFrom(blocking, ImportTrigger.STARTUP));
			assertThat(fetching.await(30, TimeUnit.SECONDS)).isTrue();
			long jobId = jdbcTemplate.queryForObject("SELECT id FROM import_job", Long.class);

			importService.failInFlightJobs();

			assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class, jobId))
				.isEqualTo("FAILED");
			assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM import_job WHERE id = ?",
					String.class, jobId))
				.isEqualTo("종료됨: 서버가 가져오기 중에 멈춤");

			// 멈추지 못한 가져오기가 뒤늦게 끝나도 예외를 던지지 않고, 정리된 기록을 덮어쓰지 않는다
			release.countDown();
			assertThat(running.get(30, TimeUnit.SECONDS)).isEmpty();
			assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM import_job WHERE id = ?",
					String.class, jobId))
				.isEqualTo("종료됨: 서버가 가져오기 중에 멈춤");

			// 끝난 작업은 다시 정리하지 않는다
			importService.failInFlightJobs();
			verify(jobs, times(1)).failForShutdown(jobId);
		}
		finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void 작업이_이미_끝나_있으면_제거도_반영도_하지_않고_기록을_건드리지_않는다() {
		saveKtoPlace("남이섬", NAMI);
		importService.importFrom(FakeSource.returning(kcisa("old", "옛카페", at(5))), ImportTrigger.SCHEDULED);
		int placesBefore = placeCount();
		FakeSource fenced = FakeSource.of(() -> {
			// 다른 실행이 이 작업을 오래된 작업으로 정리한 상황
			jdbcTemplate.update(
					"UPDATE import_job SET status = 'FAILED', failure_reason = ?, finished_at = now() WHERE status = 'RUNNING'",
					"중단됨: 1시간 넘게 끝나지 않음");
			return new FetchedPlaces(List.of(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
					Set.of("a", "b"), 2, 0, 0);
		});

		Optional<ImportJobResult> result = importService.importFrom(fenced, ImportTrigger.SCHEDULED);

		assertThat(result).isEmpty();
		assertThat(placeCount()).isEqualTo(placesBefore);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM place_pet_evidence WHERE source = 'KCISA' AND source_record_id = 'old'",
				Integer.class))
			.isEqualTo(1);
		verify(placeEvidenceSync, never()).sync(argThat(p -> p.evidence().sourceRecordId().value().equals("a")), any(), any());
		verify(placeEvidenceSync, never()).remove(PetDataSource.KCISA, new SourceRecordId("old"));
		assertThat(jdbcTemplate.queryForList("SELECT status, failure_reason FROM import_job ORDER BY id DESC LIMIT 1"))
			.singleElement()
			.satisfies(row -> {
				assertThat(row.get("status")).isEqualTo("FAILED");
				assertThat(row.get("failure_reason")).isEqualTo("중단됨: 1시간 넘게 끝나지 않음");
			});
	}

	@Test
	void 제거_도중_작업이_끝나면_남은_제거를_하지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2)), kcisa("d", "델타식당", at(3)), kcisa("e", "엡실론길", at(4)),
				kcisa("f", "제타숲", at(5))), ImportTrigger.SCHEDULED);
		clearInvocations(placeEvidenceSync);
		importService.runningCheckInterval = 1;
		AtomicInteger removeCalls = new AtomicInteger();
		doAnswer(invocation -> {
			Object outcome = invocation.callRealMethod();
			if (removeCalls.incrementAndGet() == 1) {
				// 첫 제거 직후 다른 실행이 이 작업을 정리한 상황
				jdbcTemplate.update(
						"UPDATE import_job SET status = 'FAILED', failure_reason = 'x', finished_at = now(), version = version + 1 WHERE status = 'RUNNING'");
			}
			return outcome;
		}).when(placeEvidenceSync).remove(any(), any());

		// 기준 6건 중 3건만 받았다 (절반 이상이라 제거는 허용된다). d, e, f 가 제거 대상이다
		Optional<ImportJobResult> result = importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1)), kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);

		assertThat(result).isEmpty();
		assertThat(removeCalls).hasValue(1);
		verify(placeEvidenceSync, times(1)).remove(any(), any());
		// 행 반영은 제거보다 먼저 끝났다
		verify(placeEvidenceSync, times(3)).sync(any(), any(), any());
		// d, e, f 중 하나만 은퇴했다
		assertThat(activeRecordIds(PetDataSource.KCISA)).hasSize(5).containsAnyOf("d", "e", "f");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job ORDER BY id DESC LIMIT 1", String.class))
			.isEqualTo("FAILED");
		// 중단된 작업은 기준이 되지 않는다. 기준은 여전히 앞의 6건이다
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).hasValue(6);
	}

	@Test
	void 서버_종료_정리가_다른_처리에_뒤지면_먼저_커밋된_상태를_유지한다() throws Exception {
		CountDownLatch fetching = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		FakeSource blocking = FakeSource.of(() -> {
			fetching.countDown();
			try {
				release.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return new FetchedPlaces(List.of(kcisa("a", "알파카페", at(0))), Set.of("a"), 1, 0, 0);
		});
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			Future<Optional<ImportJobResult>> running = executor
				.submit(() -> importService.importFrom(blocking, ImportTrigger.STARTUP));
			assertThat(fetching.await(30, TimeUnit.SECONDS)).isTrue();
			long jobId = jdbcTemplate.queryForObject("SELECT id FROM import_job", Long.class);
			// 종료 정리가 작업을 읽은 뒤 저장하기 전에, 다른 처리가 먼저 SUCCEEDED 로 커밋한다
			armCommittedSuccessBeforeNextSave();

			importService.failInFlightJobs();

			assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class, jobId))
				.isEqualTo("SUCCEEDED");
			release.countDown();
			assertThat(running.get(30, TimeUnit.SECONDS)).isEmpty();
			assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class, jobId))
				.isEqualTo("SUCCEEDED");
		}
		finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void 오래된_작업_정리가_다른_처리에_뒤져도_가져오기는_계속한다() {
		jdbcTemplate.update("INSERT INTO import_job (source, trigger_type, status, started_at) "
				+ "VALUES ('KCISA', 'SCHEDULED', 'RUNNING', now() - interval '2 hours')");
		long staleId = jdbcTemplate.queryForObject("SELECT id FROM import_job", Long.class);
		armCommittedSuccessBeforeNextSave();

		Optional<ImportJobResult> result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED);

		assertThat(result).isPresent();
		assertThat(result.get().status()).isEqualTo("SUCCEEDED");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class, staleId))
			.isEqualTo("SUCCEEDED");
		assertThat(placeCount()).isEqualTo(1);
	}

	/**
	 * 다음 {@code save} 직전에 RUNNING 작업을 다른 트랜잭션이 SUCCEEDED 로 커밋한 상태(버전 증가)로 만든다.
	 */
	private void armCommittedSuccessBeforeNextSave() {
		AtomicBoolean armed = new AtomicBoolean(true);
		doAnswer(invocation -> {
			if (armed.compareAndSet(true, false)) {
				// 호출한 트랜잭션에 섞이지 않도록 별도 트랜잭션으로 커밋한다
				TransactionTemplate other = new TransactionTemplate(transactionManager);
				other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
				other.executeWithoutResult(status -> jdbcTemplate.update(
						"UPDATE import_job SET status = 'SUCCEEDED', finished_at = now(), version = version + 1 WHERE status = 'RUNNING'"));
			}
			return invocation.callRealMethod();
		}).when(jobRepository).save(any(PlaceImportJob.class));
	}

	@Test
	void lastEvidenceMissingRetiresPlaceInsteadOfDeleting() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2)), kcisa("d", "델타식당", at(3))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("d");

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().placesRetired()).isEqualTo(1);
		assertThat(result.counts().evidenceRemoved()).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT places_retired FROM import_job WHERE id = ?", Integer.class,
				result.id()))
			.isEqualTo(1);
		// 행과 남은 근거는 그대로 있고 은퇴 상태다
		assertThat(placeCount()).isEqualTo(4);
		assertThat(placeIdOf("d")).isEqualTo(placeId);
		assertThat(isRetired(placeId)).isTrue();
		assertThat(nearbyIds(at(3))).doesNotContain(placeId);
		assertThat(activeRecordIds(PetDataSource.KCISA)).containsExactlyInAnyOrder("a", "b", "c");
	}

	@Test
	void retiredRecordIsNotCountedInNextBaseline() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		ImportJobResult retiring = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(retiring.counts().placesRetired()).isEqualTo(1);
		clearInvocations(placeEvidenceSync);

		// c 는 여전히 원본에 없다. 은퇴한 c 는 기준 집합·알려진 레코드에 없어 다시 제거 대상이 되지 않는다
		FakeSource next = FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)));
		ImportJobResult result = importService.importFrom(next, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.removalSkipped()).isFalse();
		assertThat(result.counts().placesRetired()).isZero();
		assertThat(result.counts().evidenceRemoved()).isZero();
		verify(placeEvidenceSync, never()).remove(any(), any());
		assertThat(next.receivedKnown).containsOnlyKeys("a", "b");
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).hasValue(2);
	}

	@Test
	void sameRecordReturningRevivesPlaceWithSameId() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("c");
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		assertThat(isRetired(placeId)).isTrue();

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2), "목줄 착용")), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(3, 3, 0, 1, 2, 0, 0, 0, 0));
		assertThat(placeCount()).isEqualTo(3);
		assertThat(placeIdOf("c")).isEqualTo(placeId);
		assertThat(isRetired(placeId)).isFalse();
		assertThat(nearbyIds(at(2))).containsExactly(placeId);
		assertThat(jdbcTemplate.queryForObject("SELECT conditions FROM place_pet_evidence WHERE place_id = ?",
				String.class, placeId))
			.isEqualTo("목줄 착용");
	}

	@Test
	void renamedRecordWithin100mRevivesRetiredPlaceAndDropsLeftover() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("C|old addr", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("C|old addr");
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		assertThat(isRetired(placeId)).isTrue();
		Location fiftyMetersNorth = new Location(at(2).lat() + 0.00045, at(2).lng());

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("C|new addr", "감마 미술관", fiftyMetersNorth)), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(3, 3, 0, 1, 2, 0, 0, 0, 0));
		assertThat(placeCount()).isEqualTo(3);
		assertThat(isRetired(placeId)).isFalse();
		assertThat(jdbcTemplate.queryForList(
				"SELECT source || ':' || source_record_id FROM place_pet_evidence WHERE place_id = ?", String.class,
				placeId))
			.containsExactly("KCISA:C|new addr");
	}

	@Test
	void otherSourceReviveKeepsOriginalRecordLinkedToSamePlace() {
		importService.importFrom(FakeSource.returning(kcisa("X", "남이섬", NAMI), kcisa("a", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED);
		long namiId = placeIdOf("X");
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		assertThat(isRetired(namiId)).isTrue();
		Location fiftyMetersNorth = new Location(NAMI.lat() + 0.00045, NAMI.lng());

		// 다른 출처(KTO)의 이웃 레코드가 은퇴한 장소를 되살린다. 원래 KCISA 근거는 지우지 않는다
		importService.importFrom(FakeSource.returning(kto("k", "남이섬노래박물관", fiftyMetersNorth)).as(PetDataSource.KTO),
				ImportTrigger.SCHEDULED);
		assertThat(isRetired(namiId)).isFalse();
		assertThat(evidencesOf(namiId)).containsExactly("KCISA:X", "KTO:k");

		// 원래 레코드 X 가 돌아오면 레코드 ID 로 같은 장소에 붙는다
		importService.importFrom(FakeSource.returning(kcisa("X", "남이섬", NAMI), kcisa("a", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED);

		assertThat(placeIdOf("X")).isEqualTo(namiId);
		assertThat(evidencesOf(namiId)).containsExactly("KCISA:X", "KTO:k");
	}

	private List<String> evidencesOf(long placeId) {
		return jdbcTemplate.queryForList(
				"SELECT source || ':' || source_record_id FROM place_pet_evidence WHERE place_id = ? ORDER BY 1",
				String.class, placeId);
	}

	@Test
	void neighborArrivingFirstCannotStealRetiredPlaceWhenOriginalIsSeen() {
		importService.importFrom(FakeSource.returning(kcisa("X", "남이섬", NAMI), kcisa("a", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED);
		long namiId = placeIdOf("X");
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		assertThat(isRetired(namiId)).isTrue();
		Location fiftyMetersNorth = new Location(NAMI.lat() + 0.00045, NAMI.lng());

		// 이웃 Y 가 원래 레코드 X 보다 먼저 온다
		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("Y", "남이섬노래박물관", fiftyMetersNorth), kcisa("X", "남이섬", NAMI),
					kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(4, 4, 1, 1, 2, 0, 0, 0, 0));
		assertThat(placeCount()).isEqualTo(4);
		assertThat(placeIdOf("X")).isEqualTo(namiId);
		assertThat(placeIdOf("Y")).isNotEqualTo(namiId);
		assertThat(isRetired(namiId)).isFalse();
		assertThat(evidenceCount(namiId)).isEqualTo(1);
	}

	@Test
	void retiredPlaceLeftoverIsNotRemovedAgain() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED);
		long placeId = placeIdOf("b");
		assertThat(isRetired(placeId)).isTrue();

		assertThat(placeEvidenceSync.remove(PetDataSource.KCISA, new SourceRecordId("b")))
			.isEqualTo(SyncOutcome.NOT_FOUND);
		assertThat(isRetired(placeId)).isTrue();
		assertThat(evidenceCount(placeId)).isEqualTo(1);
	}

	@Test
	void 받은_수가_기준의_절반보다_적으면_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2)), kcisa("d", "델타식당", at(3))), ImportTrigger.SCHEDULED);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.removalSkipped()).isTrue();
		assertThat(result.counts().placesRetired()).isZero();
		assertThat(result.counts().evidenceRemoved()).isZero();
		assertThat(placeCount()).isEqualTo(4);
		assertThat(jdbcTemplate.queryForObject("SELECT removal_skipped FROM import_job WHERE id = ?",
				Boolean.class, result.id()))
			.isTrue();
	}

	@Test
	void 반영_실패로_제거를_건너뛴_뒤_같은_원본으로_다시_가져오면_제거한다() {
		loadFourAndFailOneOfTwoNewRecords();

		// 기준 집합은 5건이 됐지만 기준 건수는 마지막 정상 완료 작업의 4건이라 2건으로도 제거한다
		ImportJobResult retried = importService
			.importFrom(FakeSource.returning(kcisa("e", "엡실론길", at(4)), kcisa("f", "제타숲", at(5))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(retried.removalSkipped()).isFalse();
		assertThat(retried.counts()).isEqualTo(new ImportCounts(2, 2, 1, 0, 1, 0, 4, 0, 0));
		assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("e", "f");
	}

	@Test
	void 가져온_레코드가_없는_첫_기동_작업은_제거_기준이_되지_않는다() {
		loadFourAndFailOneOfTwoNewRecords();
		// 다른 인스턴스가 먼저 적재해 바로 끝난 첫 기동 작업 (건수가 모두 0, 제거를 건너뛰지 않음)
		ImportJobResult startup = importService.importFrom(FakeSource.returning(), ImportTrigger.STARTUP)
			.orElseThrow();
		assertThat(startup.counts()).isEqualTo(ImportCounts.zero());
		assertThat(startup.removalSkipped()).isFalse();

		ImportJobResult retried = importService
			.importFrom(FakeSource.returning(kcisa("e", "엡실론길", at(4)), kcisa("f", "제타숲", at(5))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(retried.removalSkipped()).isFalse();
		assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("e", "f");
	}

	@Test
	void 몇_행만_돌려주는_원본은_반복해도_계속_제거를_건너뛴다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("c", "감마미술관", at(2)), kcisa("d", "델타식당", at(3))), ImportTrigger.SCHEDULED);

		for (int i = 0; i < 3; i++) {
			ImportJobResult broken = importService
				.importFrom(FakeSource.returning(kcisa("z", "고장난행", at(6))), ImportTrigger.SCHEDULED)
				.orElseThrow();

			assertThat(broken.removalSkipped()).isTrue();
			assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("a", "b", "c", "d", "z");
		}

		// 건너뛴 실행은 기준이 되지 않아 기준 건수는 여전히 4건이다. 정상 원본이 돌아오면 사라진 레코드를 지운다
		ImportJobResult recovered = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(recovered.removalSkipped()).isFalse();
		assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("a", "b", "c");
	}

	/**
	 * 사라진 레코드 제거가 (일부라도) 실패한 작업은 기준 건수가 되지 않는다. 그렇지 않으면 DB 에 8건이 남았는데 기준이 4건으로
	 * 내려가, 다음에 2건만 받아도 6건을 한꺼번에 지운다. 일시 장애가 지나 정상 원본(4건)을 다시 받으면 남은 레코드를 지우고 그
	 * 작업이 새 기준이 된다.
	 */
	@ParameterizedTest(name = "제거 실패 {0}건")
	@ValueSource(ints = { 4, 1 })
	void 제거에_실패한_작업은_기준이_되지_않아_다음에_원본이_더_줄면_지우지_않는다(int failingRemovals) {
		ImportJobResult clean = importService.importFrom(FakeSource.returning(eight()), ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(clean.removalSkipped()).isFalse();
		Set<String> failing = Set.of("e", "f", "g", "h").stream()
			.sorted()
			.limit(failingRemovals)
			.collect(Collectors.toSet());
		AtomicBoolean removalBroken = new AtomicBoolean(true);
		doAnswer(invocation -> {
			SourceRecordId recordId = invocation.getArgument(1);
			if (removalBroken.get() && failing.contains(recordId.value())) {
				throw new RuntimeException("제거 실패");
			}
			return invocation.callRealMethod();
		}).when(placeEvidenceSync).remove(any(), any());

		// 기준 8건 중 4건을 받아 제거를 시도했지만 일부 또는 전부 실패했다
		ImportJobResult partial = importService
			.importFrom(FakeSource.returning(Arrays.copyOf(eight(), 4)), ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(partial.status()).isEqualTo("SUCCEEDED");
		assertThat(partial.removalSkipped()).isFalse();
		assertThat(partial.counts().failed()).isEqualTo(failingRemovals);
		assertThat(partial.counts().placesRetired()).isEqualTo(4 - failingRemovals);
		assertThat(kcisaRecordIds()).hasSize(4 + failingRemovals);
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).hasValue(8);
		removalBroken.set(false);

		// 원본이 더 줄어 2건: 기준은 여전히 앞의 정상 완료 8건이라 절반 미만으로 건너뛴다
		ImportJobResult shrunk = importService
			.importFrom(FakeSource.returning(Arrays.copyOf(eight(), 2)), ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(shrunk.removalSkipped()).isTrue();
		assertThat(kcisaRecordIds()).hasSize(4 + failingRemovals);
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).hasValue(8);

		// 정상 원본(4건)이 돌아오면 남은 레코드를 지우고 이 작업이 새 기준이 된다
		ImportJobResult recovered = importService
			.importFrom(FakeSource.returning(Arrays.copyOf(eight(), 4)), ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(recovered.removalSkipped()).isFalse();
		assertThat(recovered.counts().failed()).isZero();
		assertThat(recovered.counts().placesRetired()).isEqualTo(failingRemovals);
		assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("a", "b", "c", "d");
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).hasValue(4);
	}

	@Test
	void 첫_적재에_값이_깨진_행이_있으면_기준이_되지_않는다() {
		FakeSource firstLoad = FakeSource.of(() -> new FetchedPlaces(List.of(eight()),
				Set.of("a", "b", "c", "d", "e", "f", "g", "h", "broken"), 9, 0, 1));

		ImportJobResult result = importService.importFrom(firstLoad, ImportTrigger.SCHEDULED).orElseThrow();

		// 기준 집합이 비어 있어 제거를 건너뛴 것으로 기록되지는 않지만, 깨진 행 때문에 기준은 아니다
		assertThat(result.removalSkipped()).isFalse();
		assertThat(result.counts().invalid()).isEqualTo(1);
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KCISA)).isEmpty();
	}

	@Test
	void 구면으로_100m_이내면_타원체_거리로_100m를_넘어도_다른_출처_장소에_합친다() {
		Location origin = new Location(37.0, 127.0);
		Location boundary = new Location(37.0, 127.001125);
		long ktoPlaceId = saveKtoPlace("남이섬", origin);
		// 전제: 판정(구면) 거리는 100m 이내지만 PostGIS(WGS84 타원체) 100m 반경 조회에는 걸리지 않는다
		assertThat(origin.distanceMetersTo(boundary)).isLessThanOrEqualTo(100);
		List<Place> withinPlain100m = new TransactionTemplate(transactionManager)
			.execute(status -> placeRepository.findNearby(boundary, new SearchRadius(100)));
		assertThat(withinPlain100m).isEmpty();

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("nami", "남이섬", boundary)), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().merged()).isEqualTo(1);
		assertThat(result.counts().registered()).isZero();
		assertThat(placeCount()).isEqualTo(1);
		assertThat(evidenceCount(ktoPlaceId)).isEqualTo(2);
	}

	/** 서로 합쳐지지 않는 a~h 8건 */
	@Test
	void incrementalRunKeepsRemovalReference() {
		String[] ids = { "k0", "k1", "k2", "k3", "k4", "k5", "k6", "k7", "k8", "k9" };
		ImportedPlace[] all = new ImportedPlace[ids.length];
		for (int i = 0; i < ids.length; i++) {
			all[i] = kto(ids[i], "장소" + ids[i], at(i));
		}
		Set<String> allIds = Set.of(ids);
		importService.importFrom(FakeSource.returning(all).as(PetDataSource.KTO), ImportTrigger.SCHEDULED);

		// 증분 실행: 10건을 확인했고 그중 1건만 상세를 새로 받았다
		FakeSource incremental = FakeSource.of(() -> new FetchedPlaces(List.of(all[0]), allIds, 10, 0, 0))
			.as(PetDataSource.KTO);
		ImportJobResult second = importService.importFrom(incremental, ImportTrigger.SCHEDULED).orElseThrow();
		assertThat(second.counts().fetched()).isEqualTo(10);
		assertThat(jobs.lastCompletedFetchedCount(PetDataSource.KTO)).hasValue(10);

		// 잘린 목록(1건)은 기준 10건의 절반 미만이라 제거하지 않는다
		FakeSource truncated = FakeSource.of(() -> new FetchedPlaces(List.of(), Set.of("k0"), 1, 0, 0))
			.as(PetDataSource.KTO);
		ImportJobResult third = importService.importFrom(truncated, ImportTrigger.SCHEDULED).orElseThrow();
		assertThat(third.removalSkipped()).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence WHERE source = 'KTO'",
				Integer.class)).isEqualTo(10);
	}

	private static ImportedPlace[] eight() {
		String[] ids = { "a", "b", "c", "d", "e", "f", "g", "h" };
		ImportedPlace[] places = new ImportedPlace[ids.length];
		for (int i = 0; i < ids.length; i++) {
			places[i] = kcisa(ids[i], "장소" + ids[i], at(i));
		}
		return places;
	}

	/**
	 * 정상 완료 작업으로 a~d 4건을 적재한 뒤, 새 원본 e·f 중 f 의 반영이 실패해 제거를 건너뛴 상태를 만든다. DB 에는 5건이
	 * 남는다. f 의 반영 실패는 한 번만 일어난다.
	 */
	private void loadFourAndFailOneOfTwoNewRecords() {
		ImportJobResult clean = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
					kcisa("c", "감마미술관", at(2)), kcisa("d", "델타식당", at(3))), ImportTrigger.SCHEDULED)
			.orElseThrow();
		assertThat(clean.removalSkipped()).isFalse();
		AtomicBoolean failOnce = new AtomicBoolean(true);
		doAnswer(invocation -> {
			ImportedPlace place = invocation.getArgument(0);
			if ("f".equals(place.evidence().sourceRecordId().value()) && failOnce.compareAndSet(true, false)) {
				throw new RuntimeException("행 처리 실패");
			}
			return invocation.callRealMethod();
		}).when(placeEvidenceSync).sync(any(), any(), any());

		ImportJobResult partial = importService
			.importFrom(FakeSource.returning(kcisa("e", "엡실론길", at(4)), kcisa("f", "제타숲", at(5))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(partial.removalSkipped()).isTrue();
		assertThat(partial.counts().failed()).isEqualTo(1);
		assertThat(kcisaRecordIds()).containsExactlyInAnyOrder("a", "b", "c", "d", "e");
	}

	@Test
	void 값이_깨진_행의_장소는_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		// b 는 이번에 값 검증에 실패했지만 원본에는 남아 있다
		FakeSource source = FakeSource
			.of(() -> new FetchedPlaces(List.of(kcisa("a", "알파카페", at(0))), Set.of("a", "b"), 2, 0, 1));

		ImportJobResult result = importService.importFrom(source, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.counts()).isEqualTo(new ImportCounts(2, 1, 0, 0, 1, 0, 0, 1, 0));
		assertThat(result.removalSkipped()).isTrue();
		assertThat(placeCount()).isEqualTo(2);
	}

	@Test
	void 값이_깨진_행이_있으면_이름이_바뀐_레코드의_옛_근거를_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("A|old addr", "알파카페", at(0)),
				kcisa("b", "베타공원", at(1)), kcisa("c", "감마미술관", at(2))), ImportTrigger.SCHEDULED);
		// 새 행(A|new addr)은 이번에 값 검증에 실패해 등록되지 않았다
		FakeSource source = FakeSource.of(() -> new FetchedPlaces(
				List.of(kcisa("b", "베타공원", at(1)), kcisa("c", "감마미술관", at(2))),
				Set.of("A|new addr", "b", "c"), 3, 0, 1));

		ImportJobResult result = importService.importFrom(source, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.removalSkipped()).isTrue();
		assertThat(result.counts().evidenceRemoved()).isZero();
		assertThat(result.counts().placesRetired()).isZero();
		assertThat(placeCount()).isEqualTo(3);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM place_pet_evidence WHERE source_record_id = 'A|old addr'", Integer.class))
			.isEqualTo(1);
	}

	@Test
	void 한_행이_실패해도_나머지를_가져온다() {
		doThrow(new RuntimeException("행 처리 실패")).when(placeEvidenceSync)
			.sync(argThat(p -> p != null && "실패".equals(p.name().value())), any(), any());

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("x", "실패", at(0)), kcisa("a", "알파카페", at(1))),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.counts().failed()).isEqualTo(1);
		assertThat(result.counts().registered()).isEqualTo(1);
		assertThat(placeCount()).isEqualTo(1);
	}

	@Test
	void 가져오기가_실패하면_FAILED로_남고_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED);
		FakeSource broken = FakeSource.of(() -> {
			throw new RuntimeException("boom");
		});

		Optional<ImportJobResult> result = importService.importFrom(broken, ImportTrigger.SCHEDULED);

		assertThat(result).isPresent();
		assertThat(result.get().status()).isEqualTo("FAILED");
		assertThat(result.get().failureReason()).contains("boom").startsWith("RuntimeException");
		assertThat(placeCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class,
				result.get().id()))
			.isEqualTo("FAILED");
	}

	@Test
	void 메시지가_없는_예외도_실패_사유를_남긴다() {
		FakeSource broken = FakeSource.of(() -> {
			throw new IllegalStateException();
		});

		ImportJobResult result = importService.importFrom(broken, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.status()).isEqualTo("FAILED");
		assertThat(result.failureReason()).isEqualTo("IllegalStateException");
	}

	@Test
	void 인증키가_없으면_기록_없이_건너뛴다() {
		FakeSource source = FakeSource.returning(kcisa("a", "알파카페", at(0)));
		source.available = false;

		assertThat(importService.importFrom(source, ImportTrigger.SCHEDULED)).isEmpty();
		assertThat(jobCount()).isZero();
		assertThat(placeCount()).isZero();
	}

	@Test
	void 실행_중인_작업이_있으면_건너뛴다() {
		assertThat(jobs.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED)).isPresent();

		assertThat(importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))),
				ImportTrigger.SCHEDULED))
			.isEmpty();
		assertThat(jobCount()).isEqualTo(1);
		assertThat(placeCount()).isZero();
	}

	@Test
	void 다른_인스턴스가_동시에_시작하면_건너뛴다() {
		doThrow(new DataIntegrityViolationException("uq_import_job_running")).when(jobs)
			.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED);

		assertThat(importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))),
				ImportTrigger.SCHEDULED))
			.isEmpty();
		assertThat(placeCount()).isZero();
	}

	@Test
	void 한시간_넘은_RUNNING은_실패로_정리하고_실행한다() {
		jdbcTemplate.update("INSERT INTO import_job (source, trigger_type, status, started_at) "
				+ "VALUES ('KCISA', 'SCHEDULED', 'RUNNING', now() - interval '2 hours')");
		long staleId = jdbcTemplate.queryForObject("SELECT id FROM import_job", Long.class);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class, staleId))
			.isEqualTo("FAILED");
		assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM import_job WHERE id = ?", String.class,
				staleId))
			.startsWith("중단됨");
	}

	@Test
	void 이_출처의_근거가_없을_때만_첫_가져오기를_한다() {
		// KCISA 근거가 있으면 출처를 들여다보지도 않는다
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED);

		assertThat(importService.runInitialImportIfNoEvidence(PetDataSource.KCISA)).isEmpty();
		verify(kcisaSource, never()).isAvailable();
		verify(kcisaSource, never()).fetch(any());

		// 근거가 없으면 실제 출처(KcisaApiSource)로 가져오기를 시도한다. 테스트 환경에는 인증키가 없어 기록 없이 끝난다
		jdbcTemplate.update("DELETE FROM place");
		int jobsBefore = jobCount();

		assertThat(importService.runInitialImportIfNoEvidence(PetDataSource.KCISA)).isEmpty();
		verify(kcisaSource).isAvailable();
		verify(kcisaSource, never()).fetch(any());
		assertThat(jobCount()).isEqualTo(jobsBefore);
	}

	@Test
	void KCISA_장소가_있어도_KTO_근거가_없으면_KTO_첫_가져오기를_한_뒤_다시는_하지_않는다() {
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED);
		ImportedPlace kto = kto("k1", "베타공원", at(1));
		doReturn(true).when(ktoSource).isAvailable();
		doReturn(new FetchedPlaces(List.of(kto), Set.of("k1"), 1, 0, 0)).when(ktoSource).fetch(any());

		ImportJobResult first = importService.runInitialImportIfNoEvidence(PetDataSource.KTO).orElseThrow();

		assertThat(first.status()).isEqualTo("SUCCEEDED");
		assertThat(first.source()).isEqualTo("KTO");
		assertThat(placeCount()).isEqualTo(2);
		assertThat(importService.runInitialImportIfNoEvidence(PetDataSource.KTO)).isEmpty();
	}

	@Test
	void KTO_레코드를_KCISA_장소에_합친다() {
		importService.importFrom(FakeSource.returning(kcisa("nami", "남이섬", NAMI)), ImportTrigger.SCHEDULED);
		Location thirtyMetersNorth = new Location(NAMI.lat() + 0.00027, NAMI.lng());

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kto("k-nami", "남이섬", thirtyMetersNorth)).as(PetDataSource.KTO),
					ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().merged()).isEqualTo(1);
		assertThat(placeCount()).isEqualTo(1);
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KCISA", "KTO");
	}

	@Test
	void 바뀌지_않은_레코드는_근거를_유지하고_알려진_확인일을_출처에_넘긴다() {
		importService.importFrom(FakeSource.returning(kto("k1", "알파카페", at(0)), kto("k2", "베타공원", at(1)))
			.as(PetDataSource.KTO), ImportTrigger.SCHEDULED);
		FakeSource second = FakeSource
			.of(() -> new FetchedPlaces(List.of(), Set.of("k1", "k2"), 2, 0, 0))
			.as(PetDataSource.KTO);

		ImportJobResult result = importService.importFrom(second, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(second.receivedKnown).containsOnlyKeys("k1", "k2");
		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.counts().evidenceRemoved()).isZero();
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KTO", "KTO");
	}

	@Test
	void 상세_조회가_중간에_멈추면_받은_것만_반영하고_제거는_건너뛴다() {
		importService.importFrom(FakeSource.returning(kto("k1", "알파카페", at(0)), kto("k2", "베타공원", at(1)))
			.as(PetDataSource.KTO), ImportTrigger.SCHEDULED);
		FakeSource partial = FakeSource
			.of(() -> new FetchedPlaces(List.of(kto("k1", "알파카페", at(0), "목줄 착용")), Set.of("k1", "k2", "k3"), 3, 0, 1))
			.as(PetDataSource.KTO);

		ImportJobResult result = importService.importFrom(partial, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.counts().evidenceRemoved()).isZero();
		assertThat(result.counts().invalid()).isEqualTo(1);
		assertThat(result.removalSkipped()).isTrue();
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KTO", "KTO");
		assertThat(placeCount()).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT conditions FROM place_pet_evidence WHERE source = 'KTO' AND source_record_id = 'k1'",
				String.class))
			.isEqualTo("목줄 착용");
	}

	@Test
	void 목록_조회가_실패하면_작업만_실패하고_근거는_지우지_않는다() {
		importService.importFrom(FakeSource.returning(kto("k1", "알파카페", at(0)), kto("k2", "베타공원", at(1)))
			.as(PetDataSource.KTO), ImportTrigger.SCHEDULED);
		FakeSource failing = FakeSource.of(() -> {
			throw new KtoApiException("quota");
		}).as(PetDataSource.KTO);

		ImportJobResult result = importService.importFrom(failing, ImportTrigger.SCHEDULED).orElseThrow();

		assertThat(result.status()).isEqualTo("FAILED");
		assertThat(evidenceSources()).containsExactlyInAnyOrder("KTO", "KTO");
		assertThat(placeCount()).isEqualTo(2);
	}

	@Test
	void 첫_기동_가져오기는_작업을_얻은_뒤_다른_인스턴스가_적재했으면_가져오지_않고_끝낸다() {
		saveKtoPlace("남이섬", NAMI);
		AtomicBoolean fetched = new AtomicBoolean();
		FakeSource source = FakeSource.of(() -> {
			fetched.set(true);
			return new FetchedPlaces(List.of(), Set.of(), 0, 0, 0);
		}).as(PetDataSource.KTO);

		ImportJobResult result = importService.importFrom(source, ImportTrigger.STARTUP).orElseThrow();

		assertThat(fetched).isFalse();
		assertThat(result.status()).isEqualTo("SUCCEEDED");
		assertThat(result.counts()).isEqualTo(new ImportCounts(0, 0, 0, 0, 0, 0, 0, 0, 0));
		assertThat(result.removalSkipped()).isFalse();
		assertThat(placeCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM import_job WHERE id = ?", String.class,
				result.id()))
			.isEqualTo("SUCCEEDED");
	}

	@Test
	void 예약_실행은_장소가_있어도_다시_확인하지_않고_가져온다() {
		saveKtoPlace("남이섬", NAMI);

		ImportJobResult result = importService
			.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0))), ImportTrigger.SCHEDULED)
			.orElseThrow();

		assertThat(result.counts().registered()).isEqualTo(1);
	}

	private static Location at(int index) {
		// 약 1.1km 간격이라 서로 합쳐질 일이 없다
		return new Location(37.50 + index * 0.01, 127.00);
	}

	private static ImportedPlace kcisa(String recordId, String name, Location location) {
		return kcisa(recordId, name, location, null);
	}

	private static ImportedPlace kcisa(String recordId, String name, Location location, String conditions) {
		return new ImportedPlace(new PlaceName(name), PlaceCategory.CULTURE, null, location, false,
				PetPolicyEvidence.of(PetDataSource.KCISA, new SourceRecordId(recordId), Set.of(PetType.DOG),
						AccompanyScope.ALL_AREAS, null, conditions, null, VERIFIED_ON));
	}

	private static ImportedPlace kto(String recordId, String name, Location location) {
		return kto(recordId, name, location, null);
	}

	private static ImportedPlace kto(String recordId, String name, Location location, String conditions) {
		return new ImportedPlace(new PlaceName(name), PlaceCategory.CULTURE, null, location, false,
				PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId(recordId), Set.of(PetType.DOG),
						AccompanyScope.ALL_AREAS, null, conditions, null, VERIFIED_ON));
	}

	@Test
	void importKeepsUserSubmittedPlaceAndMergesSameNamedRecordIntoIt() {
		long submitted = saveUserPlace("남이섬", NAMI, false);
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1))),
				ImportTrigger.SCHEDULED);
		importService.importFrom(FakeSource.returning(kcisa("a", "알파카페", at(0)), kcisa("b", "베타공원", at(1)),
				kcisa("X", "남이섬", NAMI)), ImportTrigger.SCHEDULED);

		assertThat(placeIdOf("X")).isEqualTo(submitted);
		assertThat(statusOf(submitted)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForList("SELECT source FROM place_pet_evidence WHERE place_id = ? ORDER BY 1",
				String.class, submitted))
			.containsExactly("KCISA", "USER");
	}

	@Test
	void importDoesNotReviveOrMergeIntoHiddenPlace() {
		long hidden = saveUserPlace("남이섬", NAMI, true);

		importService.importFrom(FakeSource.returning(kcisa("X", "남이섬", NAMI)), ImportTrigger.SCHEDULED);

		assertThat(placeIdOf("X")).isNotEqualTo(hidden);
		assertThat(statusOf(hidden)).isEqualTo("HIDDEN");
	}

	private long saveUserPlace(String name, Location location, boolean hidden) {
		Place place = Place.submit(new PlaceName(name), PlaceCategory.CAFE, location,
				PetPolicyEvidence.of(PetDataSource.USER, new SourceRecordId("user-" + name), Set.of(PetType.DOG),
						AccompanyScope.ALL_AREAS, null, null, null, VERIFIED_ON),
				7L);
		if (hidden) {
			place.hide();
		}
		return new TransactionTemplate(transactionManager)
			.execute(status -> placeRepository.save(place).id().orElseThrow().value());
	}

	private String statusOf(long placeId) {
		return jdbcTemplate.queryForObject("SELECT status FROM place WHERE id = ?", String.class, placeId);
	}

	private long saveKtoPlace(String name, Location location) {
		Place place = Place.register(new PlaceName(name), PlaceCategory.TOURIST_SPOT, null, location, false,
				List.of(PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId("kto-" + name), Set.of(PetType.DOG),
						AccompanyScope.PARTIAL, null, null, null, VERIFIED_ON)));
		return new TransactionTemplate(transactionManager)
			.execute(status -> placeRepository.save(place).id().orElseThrow().value());
	}

	private long placeIdOf(String sourceRecordId) {
		return jdbcTemplate.queryForObject(
				"SELECT place_id FROM place_pet_evidence WHERE source = 'KCISA' AND source_record_id = ?", Long.class,
				sourceRecordId);
	}

	/** ACTIVE 장소의 KCISA 근거 레코드. 은퇴한 장소의 남은 근거는 빼고 센다 */
	private List<String> kcisaRecordIds() {
		return activeRecordIds(PetDataSource.KCISA);
	}

	/** ACTIVE 장소에 붙은 이 출처의 근거 레코드. 은퇴한 장소의 남은 근거는 빼고 센다 */
	private List<String> activeRecordIds(PetDataSource source) {
		return jdbcTemplate.queryForList("""
				SELECT e.source_record_id FROM place_pet_evidence e
				JOIN place p ON p.id = e.place_id AND p.status = 'ACTIVE'
				WHERE e.source = ?""", String.class, source.name());
	}

	private boolean isRetired(long placeId) {
		return new TransactionTemplate(transactionManager)
			.execute(status -> placeRepository.findById(new PlaceId(placeId)).orElseThrow().isRetired());
	}

	private List<Long> nearbyIds(Location center) {
		return new TransactionTemplate(transactionManager).execute(status -> placeRepository
			.findNearby(center, new SearchRadius(100))
			.stream()
			.map(p -> p.id().orElseThrow().value())
			.toList());
	}

	private int placeCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM place", Integer.class);
	}

	private int jobCount() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM import_job", Integer.class);
	}

	private int evidenceCount(long placeId) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence WHERE place_id = ?",
				Integer.class, placeId);
	}

	private List<String> evidenceSources() {
		return jdbcTemplate.queryForList("SELECT source FROM place_pet_evidence", String.class);
	}

	/**
	 * 테스트용 출처. 스프링 빈이 아니라 실제 {@code KcisaApiSource} 와 겹치지 않는다.
	 */
	static final class FakeSource implements PetPlaceSource {

		boolean available = true;

		PetDataSource dataSource = PetDataSource.KCISA;

		/** 마지막 fetch 호출이 받은 knownVerifiedOn */
		Map<String, LocalDate> receivedKnown;

		private final Supplier<FetchedPlaces> fetcher;

		private FakeSource(Supplier<FetchedPlaces> fetcher) {
			this.fetcher = fetcher;
		}

		static FakeSource of(Supplier<FetchedPlaces> fetcher) {
			return new FakeSource(fetcher);
		}

		FakeSource as(PetDataSource source) {
			this.dataSource = source;
			return this;
		}

		static FakeSource returning(ImportedPlace... places) {
			Set<String> seen = Arrays.stream(places)
				.map(p -> p.evidence().sourceRecordId().value())
				.collect(Collectors.toSet());
			return new FakeSource(() -> new FetchedPlaces(List.of(places), seen, places.length, 0, 0));
		}

		@Override
		public PetDataSource source() {
			return dataSource;
		}

		@Override
		public boolean isAvailable() {
			return available;
		}

		@Override
		public FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn) {
			receivedKnown = knownVerifiedOn;
			return fetcher.get();
		}

	}

}
