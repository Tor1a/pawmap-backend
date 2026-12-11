package com.pawmap.review.application;

/**
 * 신고할 수 있는 리뷰와 작성자 (자기 리뷰 신고를 거부하는 데 쓴다).
 */
public record ReviewReportTarget(long reviewId, long authorId) {
}
