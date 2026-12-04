package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * WGS84(EPSG:4326) 좌표.
 */
@Embeddable
public record Location(
		@Column(name = "latitude", nullable = false) double lat,
		@Column(name = "longitude", nullable = false) double lng) {

	public Location {
		if (Double.isNaN(lat) || lat < -90 || lat > 90) {
			throw new IllegalArgumentException("위도는 -90 ~ 90 범위여야 합니다: " + lat);
		}
		if (Double.isNaN(lng) || lng < -180 || lng > 180) {
			throw new IllegalArgumentException("경도는 -180 ~ 180 범위여야 합니다: " + lng);
		}
	}

	/** 평균 지구 반지름(미터, IUGG). */
	private static final double EARTH_RADIUS_METERS = 6_371_008.8;

	/**
	 * 다른 좌표까지의 구면 거리(미터, haversine). 지구를 구로 보므로 PostGIS geography(타원체) 거리와 0.5% 안쪽으로 다를 수
	 * 있다.
	 */
	public double distanceMetersTo(Location other) {
		double phi1 = Math.toRadians(lat);
		double phi2 = Math.toRadians(other.lat);
		double dPhi = phi2 - phi1;
		double dLambda = Math.toRadians(other.lng - lng);
		double h = Math.sin(dPhi / 2) * Math.sin(dPhi / 2)
				+ Math.cos(phi1) * Math.cos(phi2) * Math.sin(dLambda / 2) * Math.sin(dLambda / 2);
		return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h)));
	}

}
