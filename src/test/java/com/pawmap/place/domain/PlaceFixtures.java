package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 테스트용 장소·근거. 원본 레코드 ID 는 DB 유니크 제약에 걸리지 않도록 매번 새로 만든다.
 */
public final class PlaceFixtures {

	public static final LocalDate VERIFIED_ON = LocalDate.of(2022, 11, 30);

	private PlaceFixtures() {
	}

	public static PetPolicyEvidence evidence(PetType... pets) {
		return evidence(PetDataSource.KCISA, uniqueRecordId(), pets);
	}

	public static PetPolicyEvidence evidence(PetDataSource source, String recordId, PetType... pets) {
		return PetPolicyEvidence.of(source, new SourceRecordId(recordId), Set.of(pets), AccompanyScope.ALL_AREAS, null,
				null, null, VERIFIED_ON);
	}

	public static Place place(String name, Address address, Location location, PetType... pets) {
		return Place.register(new PlaceName(name), PlaceCategory.CAFE, address, location, false,
				List.of(evidence(pets)));
	}

	public static String uniqueRecordId() {
		return UUID.randomUUID().toString();
	}

}
