package com.pawmap.report.domain;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * 신고 대상 (다른 애그리거트를 ID 로만 가리킨다).
 */
@Embeddable
public record ReportTarget(
		@Enumerated(EnumType.STRING) @Column(name = "target_type", nullable = false, length = 10) ReportTargetType type,
		@Column(name = "target_id", nullable = false) long targetId) {

	public ReportTarget {
		Objects.requireNonNull(type, "type");
		if (targetId <= 0) {
			throw new InvalidReportException("신고 대상 ID 는 양수여야 합니다: " + targetId);
		}
	}

}
