package com.pawmap.report.infrastructure;

import com.pawmap.report.domain.Report;
import com.pawmap.report.domain.ReportTarget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ReportJpaRepository extends JpaRepository<Report, Long> {

	boolean existsByTargetAndReporterId(ReportTarget target, long reporterId);

	long countByTarget(ReportTarget target);

	/**
	 * PostgreSQL 트랜잭션 수준 advisory lock. 커밋·롤백 때 풀린다. pg_advisory_xact_lock 은 void 를 돌려주므로 1 로 감싼다.
	 */
	@Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:classId, :objectId)) AS l", nativeQuery = true)
	int advisoryXactLock(@Param("classId") int classId, @Param("objectId") int objectId);

}
