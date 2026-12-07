package com.pawmap.place.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import com.pawmap.place.domain.ImportCounts;
import com.pawmap.place.domain.ImportTrigger;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceImportJob;
import com.pawmap.place.domain.PlaceImportJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가져오기 작업 기록({@link PlaceImportJob})의 시작·종료. 메서드마다 트랜잭션 하나다.
 * <p>
 * 상태 전이({@link #succeed}, {@link #fail}, {@link #failStale}, {@link #failForShutdown})는 낙관적 락을 쓴다. 같은
 * 작업을 다른 경로가 먼저 끝내면 {@link org.springframework.dao.OptimisticLockingFailureException} 이 나며, 호출자가
 * 잡아 먼저 커밋된 상태를 유지한다.
 */
@Service
public class PlaceImportJobs {

	private static final Logger log = LoggerFactory.getLogger(PlaceImportJobs.class);

	static final String STALE_REASON = "중단됨: 1시간 넘게 끝나지 않음";

	static final String SHUTDOWN_REASON = "종료됨: 서버가 가져오기 중에 멈춤";

	private final PlaceImportJobRepository jobRepository;

	private final Clock clock;

	public PlaceImportJobs(PlaceImportJobRepository jobRepository, Clock clock) {
		this.jobRepository = jobRepository;
		this.clock = clock;
	}

	/**
	 * 같은 출처에서 1시간 넘게 끝나지 않은 RUNNING 작업. {@link #failStale} 로 하나씩 정리한다.
	 */
	@Transactional(readOnly = true)
	public List<Long> findStaleRunningIds(PetDataSource source) {
		Instant now = clock.instant();
		return jobRepository.findRunning(source)
			.stream()
			.filter(job -> job.isStale(now))
			.map(job -> job.id().orElseThrow())
			.toList();
	}

	/**
	 * 1시간 넘게 끝나지 않은 작업을 실패로 정리한다. 그사이 끝났거나 아직 1시간이 안 됐으면 아무것도 하지 않는다.
	 */
	@Transactional
	public void failStale(long jobId) {
		Instant now = clock.instant();
		jobRepository.findById(jobId).filter(job -> job.isStale(now)).ifPresent(job -> {
			log.warn("{} 가져오기 작업 {}이 1시간 넘게 끝나지 않아 실패로 정리합니다", job.source(), jobId);
			job.fail(STALE_REASON, now);
			jobRepository.save(job);
			jobRepository.flush();
		});
	}

	/**
	 * 같은 출처에서 아직 끝나지 않은 작업. 건너뛸 때 로그에 남기려고 쓴다.
	 */
	@Transactional(readOnly = true)
	public List<ImportJobResult> findRunning(PetDataSource source) {
		return jobRepository.findRunning(source).stream().map(ImportJobResult::from).toList();
	}

	/**
	 * 같은 출처의 마지막 정상 완료 작업이 가져온 레코드 수. 사라진 근거 제거의 절반 안전장치 기준으로 쓴다
	 * ({@link com.pawmap.place.domain.SourceRemovalPolicy#referenceCount}).
	 * @return 그런 작업이 없으면 비어 있다
	 */
	@Transactional(readOnly = true)
	public OptionalInt lastCompletedFetchedCount(PetDataSource source) {
		return jobRepository.findLatestRemovalReference(source)
			.filter(PlaceImportJob::isRemovalReference)
			.map(job -> OptionalInt.of(job.counts().fetched()))
			.orElseGet(OptionalInt::empty);
	}

	/**
	 * 작업이 아직 RUNNING인지. 다른 실행이 실패로 정리했는지 가져오기가 확인하는 데 쓴다. 기록이 없으면 false.
	 */
	@Transactional(readOnly = true)
	public boolean isRunning(long jobId) {
		return jobRepository.findById(jobId).filter(PlaceImportJob::isRunning).isPresent();
	}

	/**
	 * 서버가 멈추는 중이라 끝내지 못한 작업을 실패로 정리한다. 그사이 끝났으면 아무것도 하지 않는다.
	 * @return 실패로 바꿨는지
	 */
	@Transactional
	public boolean failForShutdown(long jobId) {
		Instant now = clock.instant();
		Optional<PlaceImportJob> running = jobRepository.findById(jobId).filter(PlaceImportJob::isRunning);
		running.ifPresent(job -> {
			job.fail(SHUTDOWN_REASON, now);
			jobRepository.save(job);
			jobRepository.flush();
		});
		return running.isPresent();
	}

	/**
	 * 작업을 시작한다. 1시간 넘게 끝나지 않은 작업은 호출자가 먼저 {@link #failStale} 로 정리한다.
	 * <p>
	 * 다른 인스턴스가 동시에 시작하면 DB 부분 유니크 인덱스 위반으로
	 * {@link org.springframework.dao.DataIntegrityViolationException} 이 난다. 이 트랜잭션은 롤백되므로 호출자가 잡아
	 * 건너뛴다.
	 * @return 새 작업의 ID. 같은 출처의 작업이 실행 중이면 비어 있다
	 */
	@Transactional
	public Optional<Long> start(PetDataSource source, ImportTrigger trigger) {
		if (!jobRepository.findRunning(source).isEmpty()) {
			return Optional.empty();
		}
		PlaceImportJob started = jobRepository.save(PlaceImportJob.start(source, trigger, clock.instant()));
		jobRepository.flush();
		return started.id();
	}

	@Transactional
	public ImportJobResult succeed(long jobId, ImportCounts counts, boolean removalSkipped) {
		PlaceImportJob job = load(jobId);
		job.succeed(counts, removalSkipped, clock.instant());
		PlaceImportJob saved = jobRepository.save(job);
		jobRepository.flush();
		return ImportJobResult.from(saved);
	}

	@Transactional
	public ImportJobResult fail(long jobId, String reason) {
		PlaceImportJob job = load(jobId);
		job.fail(reason, clock.instant());
		PlaceImportJob saved = jobRepository.save(job);
		jobRepository.flush();
		return ImportJobResult.from(saved);
	}

	private PlaceImportJob load(long jobId) {
		return jobRepository.findById(jobId)
			.orElseThrow(() -> new IllegalStateException("가져오기 작업이 없습니다: id=" + jobId));
	}

}
