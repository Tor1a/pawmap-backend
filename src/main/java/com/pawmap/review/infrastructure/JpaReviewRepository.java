package com.pawmap.review.infrastructure;

import java.util.Optional;

import com.pawmap.review.domain.MemberId;
import com.pawmap.review.domain.PlaceId;
import com.pawmap.review.domain.Review;
import com.pawmap.review.domain.ReviewAlreadyExistsException;
import com.pawmap.review.domain.ReviewId;
import com.pawmap.review.domain.ReviewRepository;

import org.hibernate.exception.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
class JpaReviewRepository implements ReviewRepository {

	private final ReviewJpaRepository jpaRepository;

	JpaReviewRepository(ReviewJpaRepository jpaRepository) {
		this.jpaRepository = jpaRepository;
	}

	/** V9__create_review.sql 의 (place_id, member_id) 유일 제약. */
	static final String PLACE_MEMBER_CONSTRAINT = "uq_review_place_member";

	/**
	 * 바로 flush 한다. (place_id, member_id) 유일 제약 위반이 커밋 때가 아니라 이 호출에서 드러나게 해,
	 * {@link ReviewAlreadyExistsException}으로 바꿔 알리기 위해서다. 제약은 메시지 문자열이 아니라 Hibernate 가 알려 준 제약
	 * 이름으로 판별한다.
	 */
	@Override
	public Review save(Review review) {
		try {
			return jpaRepository.saveAndFlush(review);
		}
		catch (DataIntegrityViolationException e) {
			if (isPlaceMemberViolation(e)) {
				throw new ReviewAlreadyExistsException();
			}
			throw e;
		}
	}

	private static boolean isPlaceMemberViolation(DataIntegrityViolationException e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				return PLACE_MEMBER_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
			}
		}
		return false;
	}

	@Override
	public Optional<Review> findById(ReviewId id) {
		return jpaRepository.findById(id.value());
	}

	@Override
	public boolean existsByPlaceAndMember(PlaceId placeId, MemberId memberId) {
		return jpaRepository.existsByPlaceIdAndMemberId(placeId.value(), memberId.value());
	}

	@Override
	public Optional<Review> findByPlaceAndMember(PlaceId placeId, MemberId memberId) {
		return jpaRepository.findByPlaceIdAndMemberId(placeId.value(), memberId.value());
	}

	@Override
	public void delete(Review review) {
		jpaRepository.delete(review);
	}

}
