package com.pawmap.place.application;

import java.util.List;

import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PetType;

/**
 * 장소 조회 결과. 도메인 객체를 바깥 계층에 노출하지 않기 위한 변환 결과다.
 * @param address 없으면 {@code null}
 * @param allowedPets enum 선언 순서로 정렬
 */
public record PlaceResult(long id, String name, String category, String address, double lat, double lng,
		List<String> allowedPets) {

	static PlaceResult from(Place place) {
		return new PlaceResult(place.id().orElseThrow().value(), place.name().value(), place.category().name(),
				place.address().map(Address::value).orElse(null), place.location().lat(), place.location().lng(),
				place.allowedPets().stream().map(PetType::name).toList());
	}

}
