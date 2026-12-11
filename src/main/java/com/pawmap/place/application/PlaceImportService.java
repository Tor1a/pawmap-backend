package com.pawmap.place.application;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.pawmap.place.domain.ImportCounts;
import com.pawmap.place.domain.ImportTrigger;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SourceRecordId;
import com.pawmap.place.domain.SourceRemovalPolicy;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * 공공데이터 출처의 반려동물 동반 장소를 가져와 장소에 반영하는 유스케이스.
 * <p>
 * 클래스 전체의 트랜잭션은 없다. 작업 기록의 시작·종료와 레코드 하나의 반영이 각자 트랜잭션 하나라서, 한 행이 실패해도
 * 나머지는 커밋된다.
 */
@Service
public class PlaceImportService {

	/** 작업이 아직 실행 중인지 확인하는 행 간격 */
	static final int RUNNING_CHECK_INTERVAL = 100;

	/** 테스트에서 줄일 수 있도록 필드로 둔다. 운영에서는 {@link #RUNNING_CHECK_INTERVAL} */
	int runningCheckInterval = RUNNING_CHECK_INTERVAL;

	private static final Logger log = LoggerFactory.getLogger(PlaceImportService.class);

	private final PlaceImportJobs jobs;

	private final PlaceEvidenceSync evidenceSync;

	private final PlaceRepository placeRepository;

	private final List<PetPlaceSource> sources;

	private final SourceRemovalPolicy removalPolicy = new SourceRemovalPolicy();

	/** 이 인스턴스가 시작해 아직 끝내지 않은 작업. 서버가 멈출 때 정리한다 */
	private final Set<Long> inFlightJobIds = ConcurrentHashMap.newKeySet();

	public PlaceImportService(PlaceImportJobs jobs, PlaceEvidenceSync evidenceSync, PlaceRepository placeRepository,
			List<PetPlaceSource> sources) {
		this.jobs = jobs;
		this.evidenceSync = evidenceSync;
		this.placeRepository = placeRepository;
		this.sources = List.copyOf(sources);
	}

	/**
	 * 스케줄에 따라 출처를 가져온다.
	 */
	public Optional<ImportJobResult> runScheduledKcisaImport() {
		return runScheduledImport(PetDataSource.KCISA);
	}

	public Optional<ImportJobResult> runScheduledKtoImport() {
		return runScheduledImport(PetDataSource.KTO);
	}

	public Optional<ImportJobResult> runScheduledMfdsImport() {
		return runScheduledImport(PetDataSource.MFDS);
	}

	public Optional<ImportJobResult> runInitialKcisaImportIfNoEvidence() {
		return runInitialImportIfNoEvidence(PetDataSource.KCISA);
	}

	public Optional<ImportJobResult> runInitialKtoImportIfNoEvidence() {
		return runInitialImportIfNoEvidence(PetDataSource.KTO);
	}

	public Optional<ImportJobResult> runInitialMfdsImportIfNoEvidence() {
		return runInitialImportIfNoEvidence(PetDataSource.MFDS);
	}

	public Optional<ImportJobResult> runScheduledImport(PetDataSource source) {
		return runImport(source, ImportTrigger.SCHEDULED);
	}

	/**
	 * 이 출처의 근거가 하나도 없을 때만(출처별 첫 기동) 가져온다. 다른 출처의 장소가 이미 있어도 상관없다.
	 */
	public Optional<ImportJobResult> runInitialImportIfNoEvidence(PetDataSource source) {
		if (!placeRepository.findSourceRecordIds(source).isEmpty()) {
			log.info("{} 근거가 이미 있어 첫 가져오기를 건너뜁니다", source);
			return Optional.empty();
		}
		return runImport(source, ImportTrigger.STARTUP);
	}

	public Optional<ImportJobResult> runImport(PetDataSource source, ImportTrigger trigger) {
		Optional<PetPlaceSource> found = sources.stream().filter(s -> s.source() == source).findFirst();
		if (found.isEmpty()) {
			log.warn("{} 출처 구현이 없어 가져오기를 건너뜁니다", source);
			return Optional.empty();
		}
		return importFrom(found.get(), trigger);
	}

	/**
	 * 출처에서 가져와 장소에 반영하고 작업 기록을 남긴다.
	 * @return 작업 기록. 출처를 쓸 수 없거나 같은 출처의 작업이 이미 실행 중이면 기록 없이 비어 있다. 작업이 도중에
	 * 다른 경로(오래된 작업 정리, 서버 종료)로 이미 끝나 가져오기를 중단한 경우에도 비어 있다
	 */
	public Optional<ImportJobResult> importFrom(PetPlaceSource source, ImportTrigger trigger) {
		PetDataSource dataSource = source.source();
		if (!source.isAvailable()) {
			log.warn("{} 가져오기를 건너뜁니다: 설정(인증키 등)이 없습니다", dataSource);
			return Optional.empty();
		}
		Optional<Long> jobId = start(dataSource, trigger);
		if (jobId.isEmpty()) {
			logSkippedBecauseRunning(dataSource);
			return Optional.empty();
		}
		long id = jobId.get();
		inFlightJobIds.add(id);
		log.info("{} 가져오기 시작: job={}, trigger={}", dataSource, id, trigger);
		try {
			if (trigger == ImportTrigger.STARTUP && !placeRepository.findSourceRecordIds(dataSource).isEmpty()) {
				// 첫 기동 확인과 작업 시작 사이에 다른 인스턴스가 먼저 적재했다
				log.info("다른 인스턴스가 먼저 적재해 첫 가져오기를 끝냅니다: job={}", id);
				return Optional.of(jobs.succeed(id, new ImportCounts(0, 0, 0, 0, 0, 0, 0, 0, 0), false));
			}
			Optional<ImportJobResult> result = run(source, id);
			result.ifPresent(r -> log.info("{} 가져오기 완료: job={}, counts={}, removalSkipped={}", dataSource, id,
					r.counts(), r.removalSkipped()));
			return result;
		}
		catch (RuntimeException e) {
			log.error("{} 가져오기 실패: job={}", dataSource, id, e);
			return failJob(dataSource, id, e);
		}
		finally {
			inFlightJobIds.remove(id);
		}
	}

	/**
	 * 서버가 멈출 때 이 인스턴스가 실행 중인 작업을 실패로 정리한다. 그러지 않으면 1시간 동안 다시 가져올 수 없다. 작업마다
	 * 트랜잭션 하나이고, 예외는 로그만 남긴다.
	 */
	@PreDestroy
	void failInFlightJobs() {
		for (Long id : Set.copyOf(inFlightJobIds)) {
			try {
				if (jobs.failForShutdown(id)) {
					log.warn("서버가 멈춰 가져오기 작업을 실패로 정리했습니다: job={}", id);
				}
			}
			catch (OptimisticLockingFailureException e) {
				logLostRace(id);
			}
			catch (RuntimeException e) {
				log.error("서버가 멈추는 중 가져오기 작업 정리 실패: job={}", id, e);
			}
		}
	}

	private void logSkippedBecauseRunning(PetDataSource source) {
		try {
			List<ImportJobResult> running = jobs.findRunning(source);
			if (running.isEmpty()) {
				log.info("{} 가져오기를 다른 인스턴스가 막 시작해 건너뜁니다", source);
			}
			running.forEach(job -> log.info("{} 가져오기가 이미 실행 중이라 건너뜁니다: job={}, startedAt={}", source, job.id(),
					job.startedAt()));
		}
		catch (RuntimeException e) {
			log.info("{} 가져오기가 이미 실행 중이라 건너뜁니다", source);
		}
	}

	/**
	 * 서버가 멈추면서 작업이 먼저 실패로 정리됐으면 기록을 다시 바꿀 수 없다. 그때는 기록 없이 끝낸다.
	 */
	private Optional<ImportJobResult> failJob(PetDataSource source, long id, RuntimeException cause) {
		try {
			return Optional.of(jobs.fail(id, failureReason(cause)));
		}
		catch (IllegalStateException e) {
			log.warn("{} 가져오기 작업이 이미 끝나 있어 실패로 기록하지 못했습니다: job={}, {}", source, id, e.getMessage());
			return Optional.empty();
		}
		catch (OptimisticLockingFailureException e) {
			logLostRace(id);
			return Optional.empty();
		}
	}

	private void logLostRace(long jobId) {
		log.warn("다른 처리가 먼저 작업 상태를 바꿨습니다: job={}", jobId);
	}

	private Optional<Long> start(PetDataSource source, ImportTrigger trigger) {
		// 재시작 등으로 남은 RUNNING 작업이 영원히 막지 않게 먼저 정리한다 (작업마다 트랜잭션 하나)
		for (Long staleId : jobs.findStaleRunningIds(source)) {
			try {
				jobs.failStale(staleId);
			}
			catch (OptimisticLockingFailureException e) {
				logLostRace(staleId);
			}
		}
		try {
			return jobs.start(source, trigger);
		}
		catch (DataIntegrityViolationException e) {
			// 다른 인스턴스가 같은 출처의 작업을 막 시작했다
			return Optional.empty();
		}
	}

	/**
	 * @return 작업 결과. 작업이 이미 끝나 있어 중단했으면 비어 있다
	 */
	private Optional<ImportJobResult> run(PetPlaceSource source, long jobId) {
		PetDataSource dataSource = source.source();
		// 이번 가져오기로 바뀌기 전의 기준 집합
		Set<String> baseline = placeRepository.findSourceRecordIds(dataSource);
		// 절반 안전장치의 기준 건수. 제거를 건너뛴 실행이 남긴 레코드로 부풀지 않게 마지막 정상 완료 작업의 건수를 쓴다.
		// 정상 완료 = 실패·깨진 행 없이 DB 를 원본과 같게 만든 작업 (PlaceImportJob.isRemovalReference)
		int reference = removalPolicy.referenceCount(baseline.size(), jobs.lastCompletedFetchedCount(dataSource));
		FetchedPlaces fetched = source.fetch(placeRepository.findVerifiedOnBySourceRecordId(dataSource));

		Map<SyncOutcome, Integer> tally = new EnumMap<>(SyncOutcome.class);
		int failed = 0;

		// 행을 먼저 반영하고 사라진 레코드는 그 뒤에 제거한다. 제거를 먼저 하면, 이름·주소가 바뀐 레코드의 새 행 반영이
		// 실패했을 때 옛 근거만 지워져 장소가 사라진다. 대신 이번에 제거될 레코드(retiring)를 반영에 넘겨, 그 근거만 남은
		// 장소에 새 레코드를 합칠 수 있게 한다. 그래야 옛 근거가 다른 출처와 합쳐진 장소나 이 출처만의 장소에 남아 있어도
		// 중복 장소가 생기지 않고 장소 id 가 유지된다. 제거는 반영에 실패한 행이 없을 때만 한다.
		// 이번에 받은 레코드(seen)도 넘겨, 은퇴한 장소의 남은 근거 레코드가 이번에 돌아왔으면 이웃 레코드가 그 장소를
		// 가로채지 못하게 한다
		Set<String> seen = fetched.seenRecordIds();
		boolean removalAllowedByFetch = removalPolicy.allowsRemoval(seen.size(), baseline.size(), reference,
				fetched.invalid());
		Set<SourceRecordId> retiring = removalAllowedByFetch ? removalPolicy.removalTargets(baseline, seen)
				: Set.of();
		if (!stillRunning(jobId)) {
			return Optional.empty();
		}

		int index = 0;
		for (ImportedPlace place : fetched.places()) {
			if (index > 0 && index % runningCheckInterval == 0 && !stillRunning(jobId)) {
				return Optional.empty();
			}
			index++;
			try {
				tally.merge(evidenceSync.sync(place, retiring, seen), 1, Integer::sum);
			}
			catch (RuntimeException e) {
				failed++;
				log.error("{} 레코드 반영 실패: sourceRecordId={}", dataSource,
						place.evidence().sourceRecordId().value(), e);
			}
		}

		boolean removalSkipped = false;
		if (removalPolicy.allowsRemovalAfterSync(seen.size(), baseline.size(), reference, fetched.invalid(),
				failed)) {
			OptionalInt removalFailed = removeMissing(jobId, dataSource, retiring, tally);
			if (removalFailed.isEmpty()) {
				return Optional.empty();
			}
			if (removalFailed.getAsInt() > 0) {
				log.warn("{} 사라진 근거 제거 중 {}건이 실패해 이 작업은 다음 제거의 기준 건수가 되지 않습니다", dataSource,
						removalFailed.getAsInt());
			}
			failed += removalFailed.getAsInt();
		}
		else if (!baseline.isEmpty()) {
			removalSkipped = true;
			if (removalAllowedByFetch) {
				log.warn("{} 사라진 근거 제거를 건너뜁니다: 반영에 실패한 행이 있습니다. 반영 실패={}, 제거 대상={}", dataSource,
						failed, retiring.size());
			}
			else {
				log.warn("{} 사라진 근거 제거를 건너뜁니다: 원본 레코드 수={}, 기준 건수={}, 기존={}, 값이 깨진 행={}",
						dataSource, seen.size(), reference, baseline.size(), fetched.invalid());
			}
		}

		// 제거 기준 건수: 증분 실행에서 상세를 새로 받은 수(places)가 아니라 이번 목록에서 확인된 유효 레코드 수를 남긴다
		int confirmed = Math.max(0, seen.size() - fetched.invalid());
		ImportCounts counts = new ImportCounts(fetched.rawRows(), confirmed,
				count(tally, SyncOutcome.REGISTERED), count(tally, SyncOutcome.MERGED),
				count(tally, SyncOutcome.UPDATED), count(tally, SyncOutcome.EVIDENCE_REMOVED),
				count(tally, SyncOutcome.PLACE_RETIRED), fetched.invalid(), failed);
		try {
			return Optional.of(jobs.succeed(jobId, counts, removalSkipped));
		}
		catch (OptimisticLockingFailureException e) {
			// 가져오는 사이 다른 경로(오래된 작업 정리, 서버 종료)가 먼저 작업을 끝냈다. 먼저 커밋된 상태를 둔다
			logLostRace(jobId);
			return Optional.empty();
		}
	}

	private boolean stillRunning(long jobId) {
		if (jobs.isRunning(jobId)) {
			return true;
		}
		log.warn("작업이 더 이상 실행 중이 아니어서 중단합니다: job={}", jobId);
		return false;
	}

	/**
	 * @return 실패한 레코드 수. 작업이 더 이상 실행 중이 아니어서 중단했으면 비어 있다
	 */
	private OptionalInt removeMissing(long jobId, PetDataSource source, Set<SourceRecordId> targets,
			Map<SyncOutcome, Integer> tally) {
		int failed = 0;
		int index = 0;
		for (SourceRecordId recordId : targets) {
			if (index++ % runningCheckInterval == 0 && !stillRunning(jobId)) {
				return OptionalInt.empty();
			}
			try {
				SyncOutcome outcome = evidenceSync.remove(source, recordId);
				if (outcome == SyncOutcome.NOT_FOUND) {
					log.debug("{} 제거할 근거가 이미 없습니다: sourceRecordId={}", source, recordId.value());
				}
				else {
					tally.merge(outcome, 1, Integer::sum);
				}
			}
			catch (RuntimeException e) {
				failed++;
				log.error("{} 사라진 레코드 제거 실패: sourceRecordId={}", source, recordId.value(), e);
			}
		}
		return OptionalInt.of(failed);
	}

	private static int count(Map<SyncOutcome, Integer> tally, SyncOutcome outcome) {
		return tally.getOrDefault(outcome, 0);
	}

	private static String failureReason(RuntimeException e) {
		String name = e.getClass().getSimpleName();
		String message = e.getMessage();
		return (message == null || message.isBlank()) ? name : name + ": " + message;
	}

}
