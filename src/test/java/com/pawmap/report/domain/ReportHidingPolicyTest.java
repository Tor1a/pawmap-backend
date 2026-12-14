package com.pawmap.report.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReportHidingPolicyTest {

	private final ReportHidingPolicy policy = new ReportHidingPolicy();

	@ParameterizedTest
	@CsvSource({ "0, false", "9, false", "10, true", "11, true" })
	void hidesFromTenDistinctReporters(long reportCount, boolean hide) {
		assertThat(policy.shouldHide(reportCount)).isEqualTo(hide);
	}

}
