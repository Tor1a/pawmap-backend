package com.pawmap.place.infrastructure.kcisa;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmap.place.application.FetchedPlaces;
import com.pawmap.place.application.PetPlaceSource;
import com.pawmap.place.domain.PetDataSource;

@Component
class KcisaApiSource implements PetPlaceSource {

	private final KcisaApiClient client;
	private final KcisaProperties properties;

	KcisaApiSource(KcisaApiClient client, KcisaProperties properties) {
		this.client = client;
		this.properties = properties;
	}

	@Override
	public PetDataSource source() {
		return PetDataSource.KCISA;
	}

	@Override
	public boolean isAvailable() {
		return properties.serviceKey() != null && !properties.serviceKey().isBlank();
	}

	@Override
	public FetchedPlaces fetch(Map<String, LocalDate> knownVerifiedOn) {
		return new KcisaFacilityConverter().convert(client.fetchAll());
	}
}
