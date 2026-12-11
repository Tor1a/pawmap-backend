package com.pawmap.report.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * 신고 사유. 대상 종류마다 고를 수 있는 사유가 다르다. {@link #OTHER} 는 둘 다 된다.
 */
public enum ReportReason {

	/** 장소: 없는 곳이다 */
	NOT_EXIST(ReportTargetType.PLACE),

	/** 장소: 반려동물 동반이 안 된다 */
	PETS_NOT_ALLOWED(ReportTargetType.PLACE),

	/** 장소: 이미 있는 장소와 같다 */
	DUPLICATE(ReportTargetType.PLACE),

	/** 리뷰: 욕설·비방 */
	ABUSIVE(ReportTargetType.REVIEW),

	/** 리뷰: 광고 */
	ADVERTISEMENT(ReportTargetType.REVIEW),

	/** 리뷰: 장소와 관계없는 내용 */
	UNRELATED(ReportTargetType.REVIEW),

	OTHER(ReportTargetType.PLACE, ReportTargetType.REVIEW);

	private final Set<ReportTargetType> targetTypes;

	ReportReason(ReportTargetType first, ReportTargetType... rest) {
		this.targetTypes = EnumSet.of(first, rest);
	}

	public boolean appliesTo(ReportTargetType type) {
		return targetTypes.contains(type);
	}

}
