package com.pawmap.geocoding.presentation;

import java.util.List;

import com.pawmap.geocoding.application.SearchLocationsService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations")
class LocationController {

	private final SearchLocationsService searchLocationsService;

	LocationController(SearchLocationsService searchLocationsService) {
		this.searchLocationsService = searchLocationsService;
	}

	@GetMapping("/search")
	List<LocationCandidateResponse> search(@RequestParam(required = false) String q) {
		if (q == null) {
			throw new IllegalArgumentException("q는 필수입니다");
		}
		return searchLocationsService.search(q).stream().map(LocationCandidateResponse::from).toList();
	}

}
