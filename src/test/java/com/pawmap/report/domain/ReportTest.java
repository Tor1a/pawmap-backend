package com.pawmap.report.domain;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportTest {

	private static final Instant T0 = Instant.parse("2026-12-11T00:00:00Z");

	private static final ReportTarget PLACE = new ReportTarget(ReportTargetType.PLACE, 1);

	private static final ReportTarget REVIEW = new ReportTarget(ReportTargetType.REVIEW, 2);

	@Test
	void fileKeepsTargetReporterReasonAndMemo() {
		Report report = Report.file(PLACE, new ReporterId(3), ReportReason.NOT_EXIST, ReportMemo.of(" 문 닫음 ").orElseThrow(),
				T0);

		assertThat(report.target()).isEqualTo(PLACE);
		assertThat(report.reporterId()).isEqualTo(new ReporterId(3));
		assertThat(report.reason()).isEqualTo(ReportReason.NOT_EXIST);
		assertThat(report.memo()).hasValue(new ReportMemo("문 닫음"));
		assertThat(report.reportedAt()).isEqualTo(T0);
	}

	@Test
	void placeReasonOnReviewRejected() {
		assertThatThrownBy(() -> Report.file(REVIEW, new ReporterId(3), ReportReason.NOT_EXIST, null, T0))
			.isInstanceOf(InvalidReportException.class);
	}

	@Test
	void reviewReasonOnPlaceRejected() {
		assertThatThrownBy(() -> Report.file(PLACE, new ReporterId(3), ReportReason.ABUSIVE, null, T0))
			.isInstanceOf(InvalidReportException.class);
	}

	@Test
	void otherAllowedForBoth() {
		assertThat(Report.file(PLACE, new ReporterId(3), ReportReason.OTHER, null, T0).reason()).isEqualTo(ReportReason.OTHER);
		assertThat(Report.file(REVIEW, new ReporterId(3), ReportReason.OTHER, null, T0).reason())
			.isEqualTo(ReportReason.OTHER);
	}

	@Test
	void memoBlankBecomesEmpty() {
		assertThat(ReportMemo.of("   ")).isEmpty();
		assertThat(ReportMemo.of(null)).isEmpty();
		assertThat(ReportMemo.of("a  \n b")).hasValue(new ReportMemo("a b"));
	}

	@Test
	void memoOver200Rejected() {
		assertThat(ReportMemo.of("가".repeat(200))).isPresent();
		assertThatThrownBy(() -> ReportMemo.of("가".repeat(201))).isInstanceOf(InvalidReportException.class);
	}

	@Test
	void targetIdMustBePositive() {
		assertThatThrownBy(() -> new ReportTarget(ReportTargetType.PLACE, 0)).isInstanceOf(InvalidReportException.class);
		assertThatThrownBy(() -> new ReporterId(0)).isInstanceOf(InvalidReportException.class);
	}

}
