package com.pawmap.place.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaceImportJobTest {

	private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");

	private static final ImportCounts COUNTS = new ImportCounts(100, 90, 50, 10, 20, 3, 2, 5, 1);

	private static PlaceImportJob started() {
		return PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, NOW);
	}

	@Test
	void 시작하면_RUNNING이고_건수는_0이다() {
		PlaceImportJob job = started();

		assertThat(job.id()).isEmpty();
		assertThat(job.source()).isEqualTo(PetDataSource.KCISA);
		assertThat(job.trigger()).isEqualTo(ImportTrigger.SCHEDULED);
		assertThat(job.status()).isEqualTo(ImportStatus.RUNNING);
		assertThat(job.startedAt()).isEqualTo(NOW);
		assertThat(job.finishedAt()).isEmpty();
		assertThat(job.counts()).isEqualTo(ImportCounts.zero());
		assertThat(job.removalSkipped()).isFalse();
		assertThat(job.failureReason()).isEmpty();
	}

	@Test
	void 성공하면_건수와_종료시각을_기록한다() {
		PlaceImportJob job = started();
		Instant end = NOW.plusSeconds(30);

		job.succeed(COUNTS, true, end);

		assertThat(job.status()).isEqualTo(ImportStatus.SUCCEEDED);
		assertThat(job.counts()).isEqualTo(COUNTS);
		assertThat(job.removalSkipped()).isTrue();
		assertThat(job.finishedAt()).contains(end);
		assertThat(job.failureReason()).isEmpty();
	}

	/**
	 * 깨끗하게 끝난 작업(DB 의 출처 레코드 집합이 받은 원본과 같아진 작업)만 제거 기준이다. 표는 {@link ImportJobFixtures} 에
	 * 있고 저장소 쿼리 테스트도 같은 표를 쓴다.
	 */
	@ParameterizedTest(name = "{0} → 기준={2}")
	@MethodSource("com.pawmap.place.domain.ImportJobFixtures#removalReferenceCases")
	void 깨끗하게_끝난_작업만_제거_기준이다(String name, Function<Instant, PlaceImportJob> job, boolean reference) {
		assertThat(job.apply(NOW).isRemovalReference()).isEqualTo(reference);
	}

	@Test
	void 실패하면_사유를_기록한다() {
		PlaceImportJob job = started();
		Instant end = NOW.plusSeconds(5);

		job.fail("  연결 실패  ", end);

		assertThat(job.status()).isEqualTo(ImportStatus.FAILED);
		assertThat(job.failureReason()).contains("연결 실패");
		assertThat(job.finishedAt()).contains(end);
	}

	@Test
	void 끝난_작업은_다시_끝낼_수_없다() {
		PlaceImportJob succeeded = started();
		succeeded.succeed(COUNTS, false, NOW);
		PlaceImportJob failed = started();
		failed.fail("x", NOW);

		assertThatThrownBy(() -> succeeded.succeed(COUNTS, false, NOW)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> succeeded.fail("x", NOW)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> failed.succeed(COUNTS, false, NOW)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> failed.fail("y", NOW)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 실패_사유는_1000자로_자른다() {
		PlaceImportJob job = started();

		job.fail("가".repeat(1500), NOW);

		assertThat(job.failureReason()).hasValueSatisfying(r -> assertThat(r).hasSize(1000));
	}

	@Test
	void 실패_사유가_공백이면_거절한다() {
		assertThatThrownBy(() -> started().fail("  ", NOW)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> started().fail(null, NOW)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 인자가_잘못되면_아무것도_바꾸지_않는다() {
		PlaceImportJob job = started();

		assertThatThrownBy(() -> job.succeed(COUNTS, true, null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> job.succeed(null, true, NOW)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> job.fail("연결 실패", null)).isInstanceOf(NullPointerException.class);

		assertThat(job.status()).isEqualTo(ImportStatus.RUNNING);
		assertThat(job.counts()).isEqualTo(ImportCounts.zero());
		assertThat(job.removalSkipped()).isFalse();
		assertThat(job.finishedAt()).isEmpty();
		assertThat(job.failureReason()).isEmpty();
	}

	@Test
	void 한시간_넘은_RUNNING만_오래된_작업이다() {
		PlaceImportJob job = started();

		assertThat(job.isStale(NOW.plus(Duration.ofMinutes(59)))).isFalse();
		assertThat(job.isStale(NOW.plus(Duration.ofMinutes(61)))).isTrue();

		job.succeed(COUNTS, false, NOW);
		assertThat(job.isStale(NOW.plus(Duration.ofMinutes(61)))).isFalse();
	}

	@Test
	void 건수는_음수일_수_없다() {
		assertThatThrownBy(() -> new ImportCounts(-1, 0, 0, 0, 0, 0, 0, 0, 0))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ImportCounts(0, 0, 0, 0, 0, 0, 0, 0, -1))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
