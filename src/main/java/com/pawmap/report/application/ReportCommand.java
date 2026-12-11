package com.pawmap.report.application;

/**
 * 신고 입력. 문자열은 서비스에서 도메인 값으로 바꾼다 (모르는 값이면 400).
 * @param targetType {@code PLACE}, {@code REVIEW}
 * @param reason {@code ReportReason} 이름
 * @param memo 없으면 null
 */
public record ReportCommand(String targetType, long targetId, String reason, String memo) {
}
