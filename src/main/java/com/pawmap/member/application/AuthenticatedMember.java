package com.pawmap.member.application;

/**
 * 인증된 회원. 다른 컨텍스트가 "누가 요청했는지" 알 때 쓰는 유일한 타입이다 (member 도메인 타입을 노출하지 않는다).
 *
 * @param memberId 회원 ID
 * @param role 회원 역할 이름 ({@code USER}, {@code ADMIN})
 */
public record AuthenticatedMember(long memberId, String role) {
}
