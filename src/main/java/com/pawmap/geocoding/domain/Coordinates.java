package com.pawmap.geocoding.domain;

/**
 * WGS84 좌표.
 */
public record Coordinates(double lat, double lng) {

	public Coordinates {
		if (Double.isNaN(lat) || lat < -90 || lat > 90) {
			throw new IllegalArgumentException("위도는 -90 ~ 90 범위여야 합니다: " + lat);
		}
		if (Double.isNaN(lng) || lng < -180 || lng > 180) {
			throw new IllegalArgumentException("경도는 -180 ~ 180 범위여야 합니다: " + lng);
		}
	}

}
