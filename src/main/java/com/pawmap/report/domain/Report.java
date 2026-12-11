package com.pawmap.report.domain;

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

/**
 * 장소·리뷰 신고 (애그리거트 루트). 한 회원은 한 대상을 한 번만 신고한다(저장소의 유일 제약).
 * <p>
 * 불변식: 사유는 대상 종류에 맞아야 한다({@link ReportReason#appliesTo}).
 */
@Entity
@Table(name = "report")
public class Report {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Embedded
	private ReportTarget target;

	@Column(name = "reporter_id", nullable = false)
	private long reporterId;

	@Enumerated(EnumType.STRING)
	@Column(name = "reason", nullable = false, length = 20)
	private ReportReason reason;

	@Column(name = "memo", length = ReportMemo.MAX_LENGTH)
	private String memo;

	@Column(name = "reported_at", nullable = false, updatable = false)
	private Instant reportedAt;

	protected Report() {
	}

	private Report(ReportTarget target, ReporterId reporterId, ReportReason reason, ReportMemo memo,
			Instant reportedAt) {
		this.target = Objects.requireNonNull(target, "target");
		this.reporterId = Objects.requireNonNull(reporterId, "reporterId").value();
		this.reason = Objects.requireNonNull(reason, "reason");
		if (!reason.appliesTo(target.type())) {
			throw new InvalidReportException(target.type() + " 신고에는 " + reason + " 사유를 쓸 수 없습니다");
		}
		this.memo = memo == null ? null : memo.value();
		this.reportedAt = Objects.requireNonNull(reportedAt, "reportedAt");
	}

	/**
	 * @param memo 없으면 {@code null}
	 * @throws InvalidReportException 사유가 대상 종류에 맞지 않을 때
	 */
	public static Report file(ReportTarget target, ReporterId reporterId, ReportReason reason, ReportMemo memo,
			Instant reportedAt) {
		return new Report(target, reporterId, reason, memo, reportedAt);
	}

	/** 저장 전에는 비어 있다. */
	public Optional<ReportId> id() {
		return Optional.ofNullable(id).map(ReportId::new);
	}

	public ReportTarget target() {
		return target;
	}

	public ReporterId reporterId() {
		return new ReporterId(reporterId);
	}

	public ReportReason reason() {
		return reason;
	}

	public Optional<ReportMemo> memo() {
		return Optional.ofNullable(memo).map(ReportMemo::new);
	}

	public Instant reportedAt() {
		return reportedAt;
	}

}
