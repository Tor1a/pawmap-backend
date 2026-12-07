package com.pawmap.place.application;

import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceName;

/**
 * 출처에서 가져와 검증을 마친 장소 한 곳.
 * @param address 출처에 주소가 없으면 {@code null}
 */
public record ImportedPlace(PlaceName name, PlaceCategory category, Address address, Location location,
		boolean petDedicated, PetPolicyEvidence evidence) {
}
