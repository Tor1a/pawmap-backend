package com.pawmap.review.domain;

import java.util.Optional;

public interface ReviewRepository {

	Review save(Review review);

	Optional<Review> findById(ReviewId id);

	boolean existsByPlaceAndMember(PlaceId placeId, MemberId memberId);

	Optional<Review> findByPlaceAndMember(PlaceId placeId, MemberId memberId);

	void delete(Review review);

}
