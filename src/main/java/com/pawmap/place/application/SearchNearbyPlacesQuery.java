package com.pawmap.place.application;

/**
 * 반경 검색 조건.
 * @param radiusMeters 미터 단위
 * @param petType {@code DOG}, {@code CAT} 또는 {@code null}(필터 없음)
 */
public record SearchNearbyPlacesQuery(double lat, double lng, int radiusMeters, String petType) {
}
