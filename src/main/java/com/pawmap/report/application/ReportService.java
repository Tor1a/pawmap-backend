package com.pawmap.report.application;

import java.time.Clock;
import java.util.Optional;
import java.util.OptionalLong;

import com.pawmap.place.application.PlaceModerationService;
import com.pawmap.report.domain.InvalidReportException;
import com.pawmap.report.domain.Report;
import com.pawmap.report.domain.ReportAlreadyExistsException;
import com.pawmap.report.domain.ReportHidingPolicy;
import com.pawmap.report.domain.ReportMemo;
import com.pawmap.report.domain.ReportReason;
import com.pawmap.report.domain.ReportRepository;
import com.pawmap.report.domain.ReportTarget;
import com.pawmap.report.domain.ReportTargetType;
import com.pawmap.report.domain.ReporterId;
import com.pawmap.review.application.ReviewQueryService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소·리뷰 신고. 같은 대상 신고가 숨김 조건({@link ReportHidingPolicy})을 채우면 이벤트를 내고, 숨김은 받는 쪽이
 * 커밋 뒤에 한다(한 트랜잭션에 한 애그리거트).
 */
@Service
@Transactional
public class ReportService {

	private final ReportRepository reportRepository;

	private final PlaceModerationService placeModerationService;

	private final ReviewQueryService reviewQueryService;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final ReportHidingPolicy hidingPolicy = new ReportHidingPolicy();

	public ReportService(ReportRepository reportRepository, PlaceModerationService placeModerationService,
			ReviewQueryService reviewQueryService, ApplicationEventPublisher events, Clock clock) {
		this.reportRepository = reportRepository;
		this.placeModerationService = placeModerationService;
		this.reviewQueryService = reviewQueryService;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * @throws InvalidReportException 대상 종류·사유·메모가 규칙에 맞지 않을 때
	 * @throws ReportTargetNotFoundException 신고할 수 있는 대상이 없을 때
	 * @throws SelfReportException 자기 제보·리뷰일 때
	 * @throws DuplicateReportException 이미 신고했을 때 (동시 요청 포함)
	 */
	public void report(long memberId, ReportCommand command) {
		ReportTarget target = new ReportTarget(toEnum(command.targetType(), ReportTargetType.class, "targetType"),
				command.targetId());
		ReportReason reason = toEnum(command.reason(), ReportReason.class, "reason");
		ReportMemo memo = ReportMemo.of(command.memo()).orElse(null);
		ReporterId reporter = new ReporterId(memberId);
		Report report = Report.file(target, reporter, reason, memo, clock.instant());

		// 같은 대상의 신고를 한 번에 하나씩: 동시 신고가 서로를 못 보고 신고 수를 덜 세지 않도록 (READ COMMITTED)
		reportRepository.lockTarget(target);
		long ownerId = ownerOf(target)
			.orElseThrow(() -> new ReportTargetNotFoundException(target.type().name(), target.targetId()));
		if (ownerId == memberId) {
			throw new SelfReportException();
		}
		if (reportRepository.existsByTargetAndReporter(target, reporter)) {
			throw new DuplicateReportException();
		}
		try {
			reportRepository.save(report);
		}
		catch (ReportAlreadyExistsException e) {
			throw new DuplicateReportException();
		}
		if (hidingPolicy.shouldHide(reportRepository.countByTarget(target))) {
			events.publishEvent(new ReportThresholdReached(target.type().name(), target.targetId()));
		}
	}

	/** 신고할 수 있는 대상의 주인(제보자·작성자). 대상이 없으면 비어 있다. */
	private OptionalLong ownerOf(ReportTarget target) {
		Optional<Long> owner = switch (target.type()) {
			case PLACE -> placeModerationService.reportTarget(target.targetId()).map(t -> t.submitterId());
			case REVIEW -> reviewQueryService.reportTarget(target.targetId()).map(t -> t.authorId());
		};
		return owner.map(OptionalLong::of).orElseGet(OptionalLong::empty);
	}

	private static <E extends Enum<E>> E toEnum(String raw, Class<E> type, String field) {
		try {
			return Enum.valueOf(type, raw == null ? "" : raw);
		}
		catch (IllegalArgumentException e) {
			throw new InvalidReportException("알 수 없는 " + field + ": " + raw);
		}
	}

}
