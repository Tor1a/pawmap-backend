package com.pawmap.report.domain;

public interface ReportRepository {

	/**
	 * @throws ReportAlreadyExistsException 같은 회원이 같은 대상을 이미 신고했을 때 (동시 요청 포함)
	 */
	Report save(Report report);

	/**
	 * 같은 대상의 신고를 한 번에 하나씩 처리하도록 현재 트랜잭션이 끝날 때까지 잠근다. 동시에 들어온 신고들이 서로의 신고를
	 * 못 보고 신고 수를 덜 세는 일을 막는다. 트랜잭션 안에서 불러야 한다.
	 */
	void lockTarget(ReportTarget target);

	boolean existsByTargetAndReporter(ReportTarget target, ReporterId reporterId);

	/** 이 대상의 신고 수 (한 회원이 한 번만 신고하므로 서로 다른 신고자 수와 같다). */
	long countByTarget(ReportTarget target);

}
