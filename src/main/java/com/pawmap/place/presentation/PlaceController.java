package com.pawmap.place.presentation;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.place.application.PlaceResult;
import com.pawmap.place.application.SearchNearbyPlacesQuery;
import com.pawmap.review.application.ReviewQueryService;
import com.pawmap.review.application.ReviewSummaryResult;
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

	private final ReviewQueryService reviewQueryService;

	PlaceController(PlaceQueryService placeQueryService, ReviewQueryService reviewQueryService) {
		this.placeQueryService = placeQueryService;
		this.reviewQueryService = reviewQueryService;
	}

	@GetMapping
	List<PlaceResponse> search(@RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
			@RequestParam @DecimalMin("-180") @DecimalMax("180") double lng,
			@RequestParam(required = false) String radius,
			@RequestParam(required = false) String petType) {
		PetTypeParam petTypeParam = PetTypeParam.parse(petType);
		var query = new SearchNearbyPlacesQuery(lat, lng, RadiusParam.parse(radius),
				(petTypeParam == null) ? null : petTypeParam.name());
		return withReviewSummaries(placeQueryService.searchNearby(query));
	}

	@GetMapping("/{id}")
	PlaceResponse get(@PathVariable long id) {
		return withReviewSummaries(List.of(placeQueryService.getPlace(id))).get(0);
	}

	/** 리뷰 요약은 장소마다 조회하지 않고 한 번에 가져온다. */
	private List<PlaceResponse> withReviewSummaries(List<PlaceResult> places) {
		Set<Long> ids = places.stream().map(PlaceResult::id).collect(Collectors.toSet());
		Map<Long, ReviewSummaryResult> summaries = reviewQueryService.summaries(ids);
		return places.stream()
			.map(place -> PlaceResponse.from(place, 
					PlaceReviewSummaryResponse.from(summaries.getOrDefault(place.id(), ReviewSummaryResult.empty()))))
			.toList();
	}

}
