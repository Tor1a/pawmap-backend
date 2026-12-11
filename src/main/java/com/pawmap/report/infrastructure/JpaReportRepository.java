package com.pawmap.report.infrastructure;

import com.pawmap.report.domain.Report;
import com.pawmap.report.domain.ReportAlreadyExistsException;
import com.pawmap.report.domain.ReportRepository;
import com.pawmap.report.domain.ReportTarget;
import com.pawmap.report.domain.ReporterId;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
class JpaReportRepository implements ReportRepository {

	/** V12__create_report.sql 의 (target_type, target_id, reporter_id) 유일 제약. */
	static final String TARGET_REPORTER_CONSTRAINT = "uq_report_target_reporter";

	private final ReportJpaRepository jpaRepository;

	JpaReportRepository(ReportJpaRepository jpaRepository) {
		this.jpaRepository = jpaRepository;
	}

	/**
	 * 바로 flush 해 유일 제약 위반을 이 호출에서 {@link ReportAlreadyExistsException}으로 알린다. 제약은 Hibernate 가
	 * 알려 준 제약 이름으로 판별한다.
	 */
	@Override
	public Report save(Report report) {
		try {
			return jpaRepository.saveAndFlush(report);
		}
		catch (DataIntegrityViolationException e) {
			if (isTargetReporterViolation(e)) {
				throw new ReportAlreadyExistsException();
			}
			throw e;
		}
	}

	private static boolean isTargetReporterViolation(DataIntegrityViolationException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				return TARGET_REPORTER_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
			}
		}
		return false;
	}

	/** advisory lock 네임스페이스 (대상 종류별). 장소 제보 잠금(1001)과 겹치지 않는다. */
	static final int PLACE_LOCK_CLASS = 2001;

	static final int REVIEW_LOCK_CLASS = 2002;

	/**
	 * 대상 ID 를 int 로 접어 잠근다. 서로 다른 대상이 같은 키가 되면 잠시 더 기다릴 뿐 결과는 같다.
	 */
	@Override
	public void lockTarget(ReportTarget target) {
		int classId = switch (target.type()) {
			case PLACE -> PLACE_LOCK_CLASS;
			case REVIEW -> REVIEW_LOCK_CLASS;
		};
		jpaRepository.advisoryXactLock(classId, Long.hashCode(target.targetId()));
	}

	@Override
	public boolean existsByTargetAndReporter(ReportTarget target, ReporterId reporterId) {
		return jpaRepository.existsByTargetAndReporterId(target, reporterId.value());
	}

	@Override
	public long countByTarget(ReportTarget target) {
		return jpaRepository.countByTarget(target);
	}

}
