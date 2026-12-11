package com.pawmap.review.application;

import java.util.Set;

/**
 * 리뷰 쓰기·수정 입력. 문자열은 서비스에서 도메인 값으로 바꾼다 (모르는 값이면 400).
 *
 * @param pets 함께 간 반려동물 ({@code DOG}, {@code CAT})
 * @param sizes 강아지 크기 ({@code SMALL}, {@code MEDIUM}, {@code LARGE})
 * @param visitedArea 방문 구역 ({@code INDOOR}, {@code OUTDOOR_ONLY}, {@code PARTIAL})
 * @param revisit 또 가고 싶은지
 * @param comment 한줄평 (null·공백뿐이면 없음)
 */
public record ReviewCommand(Set<String> pets, Set<String> sizes, String visitedArea, boolean revisit,
		String comment) {
}
