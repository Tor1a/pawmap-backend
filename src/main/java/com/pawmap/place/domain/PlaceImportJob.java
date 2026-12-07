package com.pawmap.place.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 공공데이터 가져오기 작업 하나의 실행 기록 (애그리거트 루트).
 * <p>
 * 불변식
 * <ul>
 * <li>RUNNING 에서만 SUCCEEDED 또는 FAILED 로 바뀐다. 끝난 작업은 다시 끝낼 수 없다.</li>
 * <li>같은 출처의 RUNNING 작업은 하나뿐이다 (DB 부분 유니크 인덱스가 보장한다).</li>
 * </ul>
 */
@Entity
@Table(name = "import_job")
public class PlaceImportJob {

	/** 이 시간이 지나도 RUNNING 이면 비정상 종료로 본다 */
	private static final Duration STALE_AFTER = Duration.ofHours(1);

	private static final int MAX_REASON_LENGTH = 1000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "source", nullable = false, length = 10)
	private PetDataSource source;

	@Enumerated(EnumType.STRING)
	@Column(name = "trigger_type", nullable = false, length = 20)
	private ImportTrigger trigger;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private ImportStatus status;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Embedded
	private ImportCounts counts;

	@Column(name = "removal_skipped", nullable = false)
	private boolean removalSkipped;

	@Column(name = "failure_reason", columnDefinition = "text")
	private String failureReason;

	/** 낙관적 락. 두 경로가 같은 작업을 동시에 끝내려 하면 먼저 커밋한 쪽만 남는다 */
	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected PlaceImportJob() {
	}

	private PlaceImportJob(PetDataSource source, ImportTrigger trigger, Instant now) {
		this.source = Objects.requireNonNull(source, "source");
		this.trigger = Objects.requireNonNull(trigger, "trigger");
		this.startedAt = Objects.requireNonNull(now, "now");
		this.status = ImportStatus.RUNNING;
		this.counts = ImportCounts.zero();
	}

	/**
	 * 작업을 시작한다. RUNNING 상태이고 건수는 모두 0이다.
	 */
	public static PlaceImportJob start(PetDataSource source, ImportTrigger trigger, Instant now) {
		return new PlaceImportJob(source, trigger, now);
	}

	/**
	 * 작업을 성공으로 끝낸다.
	 * @param removalSkipped 안전장치 때문에 사라진 근거 제거를 건너뛰었는지
	 * @throws IllegalStateException RUNNING 이 아닐 때
	 */
	public void succeed(ImportCounts counts, boolean removalSkipped, Instant now) {
		requireRunning();
		Objects.requireNonNull(counts, "counts");
		Objects.requireNonNull(now, "now");
		this.counts = counts;
		this.removalSkipped = removalSkipped;
		this.finishedAt = now;
		this.status = ImportStatus.SUCCEEDED;
	}

	/**
	 * 작업을 실패로 끝낸다. 사유는 앞뒤 공백을 지우고 1000자까지만 남긴다.
	 * @throws IllegalArgumentException 사유가 비어 있을 때
	 * @throws IllegalStateException RUNNING 이 아닐 때
	 */
	public void fail(String reason, Instant now) {
		requireRunning();
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException("실패 사유는 비어 있을 수 없습니다");
		}
		Objects.requireNonNull(now, "now");
		String stripped = reason.strip();
		this.failureReason = stripped.length() > MAX_REASON_LENGTH ? stripped.substring(0, MAX_REASON_LENGTH)
				: stripped;
		this.finishedAt = now;
		this.status = ImportStatus.FAILED;
	}

	/**
	 * 시작한 지 1시간이 넘도록 끝나지 않은 RUNNING 작업인지. 비정상 종료한 작업을 정리할 때 쓴다.
	 */
	public boolean isStale(Instant now) {
		Objects.requireNonNull(now, "now");
		return isRunning() && startedAt.plus(STALE_AFTER).isBefore(now);
	}

	/**
	 * 사라진 근거 제거의 절반 안전장치가 기준으로 삼을 수 있는 작업인지({@link SourceRemovalPolicy#referenceCount}).
	 * <p>
	 * "깨끗하게 끝난" 작업만 기준이다. 깨끗하게 끝났다 = 작업이 끝난 뒤 DB 에 남은 그 출처의 레코드 집합이 이번에 받은 원본
	 * 집합과 정확히 같다. 그래야 기준 건수(가져온 레코드 수)가 실제 DB 상태와 원본 크기를 함께 나타낸다. 조건은 모두 필요하다.
	 * <ul>
	 * <li>SUCCEEDED: 실패·중단(오래된 작업 정리, 서버 종료, 다른 경로에 밀림)한 작업은 반영·제거가 도중에 멈췄다.</li>
	 * <li>제거를 건너뛰지 않음: 건너뛴 작업은 사라진 레코드를 DB 에 남겼다. 몇 행만 돌려주는 고장 난 원본이 기준을 끌어내리지
	 * 못하게 하는 장치이기도 하다.</li>
	 * <li>실패 0건: 행 반영이나 사라진 레코드 제거에 실패하면 DB 에 원본과 다른 레코드가 남는다. 예를 들어 기준 8건에서 4건을
	 * 받아 제거를 모두 실패하면 DB 는 8건인데, 이 작업을 기준(4건)으로 삼으면 다음에 2건만 받아도 6건을 한꺼번에 지운다.</li>
	 * <li>값이 깨진 행 0건: 깨진 행은 원본에 있지만 DB 에 반영되지 않는다. 기준 집합이 비어 있던 첫 적재는 깨진 행이 있어도
	 * 제거를 건너뛴 것으로 기록되지 않으므로({@code removalSkipped=false}) 이 조건으로 따로 뺀다.</li>
	 * <li>가져온 레코드가 있음: 0건인 성공(다른 인스턴스가 먼저 적재해 바로 끝낸 첫 기동 작업)은 원본 건수를 알려 주지
	 * 않는다. 기준이 0이면 안전장치가 꺼진다.</li>
	 * </ul>
	 * 저장소의 {@link PlaceImportJobRepository#findLatestRemovalReference} 도 같은 조건으로 찾는다. 바꿀 때는 함께 바꾼다.
	 */
	public boolean isRemovalReference() {
		return status == ImportStatus.SUCCEEDED && !removalSkipped && counts.fetched() > 0 && counts.failed() == 0
				&& counts.invalid() == 0;
	}

	/**
	 * 아직 끝나지 않았는지.
	 */
	public boolean isRunning() {
		return status == ImportStatus.RUNNING;
	}

	private void requireRunning() {
		if (!isRunning()) {
			throw new IllegalStateException("이미 끝난 작업입니다: " + status);
		}
	}

	/**
	 * 저장 전에는 비어 있다.
	 */
	public Optional<Long> id() {
		return Optional.ofNullable(id);
	}

	public PetDataSource source() {
		return source;
	}

	public ImportTrigger trigger() {
		return trigger;
	}

	public ImportStatus status() {
		return status;
	}

	public Instant startedAt() {
		return startedAt;
	}

	public Optional<Instant> finishedAt() {
		return Optional.ofNullable(finishedAt);
	}

	public ImportCounts counts() {
		return counts;
	}

	public boolean removalSkipped() {
		return removalSkipped;
	}

	public Optional<String> failureReason() {
		return Optional.ofNullable(failureReason);
	}

}
