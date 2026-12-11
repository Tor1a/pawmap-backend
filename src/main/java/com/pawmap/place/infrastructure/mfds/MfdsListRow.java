package com.pawmap.place.infrastructure.mfds;

/**
 * 식약처 "반려동물 동반 음식점" 목록 엑셀의 한 행 (업소명, 업종, 업소주소).
 */
public record MfdsListRow(String name, String industry, String address) {
}
