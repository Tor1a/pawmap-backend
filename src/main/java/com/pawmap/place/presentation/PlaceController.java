package com.pawmap.place.presentation;

import java.util.List;

import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.place.application.SearchNearbyPlacesQuery;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/places")
class PlaceController {

	private final PlaceQueryService placeQueryService;

	PlaceController(PlaceQueryService placeQueryService) {
		this.placeQueryService = placeQueryService;
	}

	@GetMapping
	List<PlaceResponse> search(@RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
			@RequestParam @DecimalMin("-180") @DecimalMax("180") double lng,
			@RequestParam(required = false) String radius,
			@RequestParam(required = false) String petType) {
		PetTypeParam petTypeParam = PetTypeParam.parse(petType);
		var query = new SearchNearbyPlacesQuery(lat, lng, RadiusParam.parse(radius),
				(petTypeParam == null) ? null : petTypeParam.name());
		return placeQueryService.searchNearby(query).stream().map(PlaceResponse::from).toList();
	}

	@GetMapping("/{id}")
	PlaceResponse get(@PathVariable long id) {
		return PlaceResponse.from(placeQueryService.getPlace(id));
	}

}
