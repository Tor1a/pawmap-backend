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

}
