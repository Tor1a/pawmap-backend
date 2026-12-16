package com.pawmap.geocoding.domain;

import java.util.Objects;

/**
 * 검색어에 대응하는 위치 후보. REGION은 주소를 갖지 않는다. placeKind는 장소 후보의 업종 구분(없으면 UNKNOWN).
 */
public record LocationCandidate(CandidateKind kind, String name, String address, Coordinates coordinates,
		PlaceKind placeKind) {

	public LocationCandidate(CandidateKind kind, String name, String address, Coordinates coordinates) {
		this(kind, name, address, coordinates, PlaceKind.UNKNOWN);
	}

	public LocationCandidate {
		if (placeKind == null) {
			placeKind = PlaceKind.UNKNOWN;
		}
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(coordinates, "coordinates");
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("후보 이름은 비어 있을 수 없습니다");
		}
		name = name.strip();
		if (address != null) {
			address = address.strip();
			if (address.isEmpty()) {
				address = null;
			}
		}
		if (kind == CandidateKind.REGION && placeKind != PlaceKind.UNKNOWN) {
			throw new IllegalArgumentException("지역 후보는 업종 구분을 가질 수 없습니다");
		}
		if (kind == CandidateKind.REGION && address != null) {
			throw new IllegalArgumentException("지역 후보는 주소를 가질 수 없습니다");
		}
	}

	public static LocationCandidate region(String name, Coordinates coordinates) {
		return new LocationCandidate(CandidateKind.REGION, name, null, coordinates);
	}

	public static LocationCandidate place(String name, String address, Coordinates coordinates) {
		return new LocationCandidate(CandidateKind.PLACE, name, address, coordinates);
	}

	public static LocationCandidate place(String name, String address, Coordinates coordinates, PlaceKind placeKind) {
		return new LocationCandidate(CandidateKind.PLACE, name, address, coordinates, placeKind);
	}

}
