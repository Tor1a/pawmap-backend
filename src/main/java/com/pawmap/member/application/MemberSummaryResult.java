package com.pawmap.member.application;

/**
 * 회원 요약 조회 결과.
 *
 * @param role 회원 역할 이름 ({@code USER}, {@code ADMIN})
 */
public record MemberSummaryResult(long id, String nickname, String role) {
}
