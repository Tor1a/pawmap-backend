package com.pawmap.review.infrastructure;

import java.util.Optional;

import com.pawmap.review.domain.Review;

import org.springframework.data.jpa.repository.JpaRepository;

interface ReviewJpaRepository extends JpaRepository<Review, Long> {

	boolean existsByPlaceIdAndMemberId(long placeId, long memberId);

	Optional<Review> findByPlaceIdAndMemberId(long placeId, long memberId);

}
