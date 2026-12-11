package com.pawmap.review.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.pawmap.member.application.MemberQueryService;
import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.review.domain.InvalidReviewException;
import com.pawmap.review.domain.MemberId;
import com.pawmap.review.domain.PetSize;
import com.pawmap.review.domain.PetType;
import com.pawmap.review.domain.PlaceId;
import com.pawmap.review.domain.Review;
import com.pawmap.review.domain.ReviewAlreadyExistsException;
import com.pawmap.review.domain.ReviewChecks;
import com.pawmap.review.domain.ReviewComment;
import com.pawmap.review.domain.ReviewId;
import com.pawmap.review.domain.ReviewRepository;
import com.pawmap.review.domain.VisitedArea;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 리뷰 쓰기·수정·삭제와 내 리뷰 조회.
 * <p>
 * 장소가 보이는지(있고 은퇴하지 않았는지)는 place application 으로 확인한다. 은퇴한 장소의 리뷰는 수정할 수 없지만(404)
 * 지울 수는 있고, 내 리뷰 조회에서는 빠진다.
 */
@Service
@Transactional
public class ReviewService {

	/** V9__create_review.sql 의 (place_id, member_id) 유일 제약. */

	/** 작성자 회원을 찾지 못했을 때의 닉네임 (member 외래 키가 있어 정상적으로는 생기지 않는다). */
	static final String UNKNOWN_NICKNAME = "알 수 없는 회원";

	private final ReviewRepository reviewRepository;

	private final PlaceQueryService placeQueryService;

	private final MemberQueryService memberQueryService;

	private final Clock clock;

	public ReviewService(ReviewRepository reviewRepository, PlaceQueryService placeQueryService,
			MemberQueryService memberQueryService, Clock clock) {
		this.reviewRepository = reviewRepository;
		this.placeQueryService = placeQueryService;
		this.memberQueryService = memberQueryService;
		this.clock = clock;
	}

	/**
	 * @throws ReviewPlaceNotFoundException 장소가 없거나 은퇴했을 때
	 * @throws InvalidReviewException 체크 항목·한줄평이 규칙에 맞지 않을 때
	 * @throws DuplicateReviewException 이미 이 장소에 리뷰를 썼을 때 (동시 요청으로 유일 제약에 걸린 경우 포함)
	 */
	public ReviewResult write(long memberId, long placeId, ReviewCommand command) {
		if (!placeQueryService.isVisible(placeId)) {
			throw new ReviewPlaceNotFoundException(placeId);
		}
		PlaceId place = new PlaceId(placeId);
		MemberId member = new MemberId(memberId);
		ReviewChecks checks = toChecks(command);
		ReviewComment comment = ReviewComment.of(command.comment()).orElse(null);
		if (reviewRepository.existsByPlaceAndMember(place, member)) {
			throw new DuplicateReviewException(placeId, memberId);
		}
		Review saved;
		try {
			saved = reviewRepository.save(Review.write(place, member, checks, comment, now()));
		}
		catch (ReviewAlreadyExistsException e) {
			throw new DuplicateReviewException(placeId, memberId);
		}
		return ReviewResult.of(saved, nickname(memberId));
	}

	/**
	 * 체크 항목·한줄평이 규칙에 맞는지만 확인한다. 제보처럼 리뷰를 나중에(이벤트로) 쓰는 흐름이 장소를 만들기 전에 부른다.
	 * @throws InvalidReviewException 규칙에 맞지 않을 때
	 */
	@Transactional(propagation = Propagation.SUPPORTS)
	public void validate(ReviewCommand command) {
		toChecks(command);
		ReviewComment.of(command.comment());
	}

	/**
	 * 제보와 함께 보낸 리뷰를 쓴다. 제보 트랜잭션이 커밋된 뒤 새 트랜잭션에서 실행한다. 이 회원의 리뷰가 이미 있으면
	 * (같은 장소를 다시 제보한 경우) 아무것도 하지 않는다.
	 * @throws ReviewPlaceNotFoundException 장소가 보이지 않을 때
	 * @throws InvalidReviewException 체크 항목·한줄평이 규칙에 맞지 않을 때
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void writeForSubmission(long memberId, long placeId, ReviewCommand command) {
		if (reviewRepository.existsByPlaceAndMember(new PlaceId(placeId), new MemberId(memberId))) {
			return;
		}
		try {
			write(memberId, placeId, command);
		}
		catch (DuplicateReviewException e) {
			// 동시에 같은 회원이 리뷰를 썼다: 이미 리뷰가 있는 것과 같다
		}
	}

	/**
	 * 신고가 쌓인 리뷰를 숨긴다. 신고 트랜잭션이 커밋된 뒤 새 트랜잭션에서 실행한다. 없으면 무시한다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void hide(long reviewId) {
		if (reviewId <= 0) {
			return;
		}
		reviewRepository.findById(new ReviewId(reviewId)).ifPresent(Review::hide);
	}

	/**
	 * @throws ReviewNotFoundException 리뷰가 없을 때
	 * @throws NotReviewAuthorException 남의 리뷰일 때
	 * @throws ReviewPlaceNotFoundException 리뷰한 장소가 은퇴했을 때
	 * @throws InvalidReviewException 체크 항목·한줄평이 규칙에 맞지 않을 때
	 */
	public ReviewResult edit(long memberId, long reviewId, ReviewCommand command) {
		Review review = authoredReview(memberId, reviewId);
		long placeId = review.placeId().value();
		if (!placeQueryService.isVisible(placeId)) {
			throw new ReviewPlaceNotFoundException(placeId);
		}
		review.edit(toChecks(command), ReviewComment.of(command.comment()).orElse(null), now());
		return ReviewResult.of(review, nickname(memberId));
	}

	/**
	 * 실제로 지운다. 장소 상태는 보지 않는다 (은퇴한 장소의 리뷰도 지울 수 있다).
	 * @throws ReviewNotFoundException 리뷰가 없을 때
	 * @throws NotReviewAuthorException 남의 리뷰일 때
	 */
	public void delete(long memberId, long reviewId) {
		reviewRepository.delete(authoredReview(memberId, reviewId));
	}

	/**
	 * 이 장소에 대한 내 리뷰 (0개 또는 1개). 장소가 없거나 은퇴했으면 빈 목록.
	 */
	@Transactional(readOnly = true)
	public List<ReviewResult> mine(long memberId, long placeId) {
		if (!placeQueryService.isVisible(placeId)) {
			return List.of();
		}
		return reviewRepository.findByPlaceAndMember(new PlaceId(placeId), new MemberId(memberId))
			.map(review -> List.of(ReviewResult.of(review, nickname(memberId))))
			.orElse(List.of());
	}

	private Review authoredReview(long memberId, long reviewId) {
		if (reviewId <= 0) { // ReviewId 가 될 수 없는 값은 존재할 수 없는 리뷰 → 404
			throw new ReviewNotFoundException(reviewId);
		}
		Review review = reviewRepository.findById(new ReviewId(reviewId))
			.orElseThrow(() -> new ReviewNotFoundException(reviewId));
		if (!review.isWrittenBy(new MemberId(memberId))) {
			throw new NotReviewAuthorException(reviewId, memberId);
		}
		return review;
	}

	private String nickname(long memberId) {
		return memberQueryService.nicknames(Set.of(memberId)).getOrDefault(memberId, UNKNOWN_NICKNAME);
	}

	/** DB(TIMESTAMPTZ)가 마이크로초까지 저장하므로 응답과 저장값이 같도록 맞춘다. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static ReviewChecks toChecks(ReviewCommand command) {
		return new ReviewChecks(toEnums(command.pets(), PetType.class, "pets"),
				toEnums(command.sizes(), PetSize.class, "sizes"),
				command.visitedArea() == null ? null : toEnum(command.visitedArea(), VisitedArea.class, "visitedArea"),
				command.revisit());
	}

	private static <E extends Enum<E>> Set<E> toEnums(Set<String> raw, Class<E> type, String field) {
		Set<E> values = EnumSet.noneOf(type);
		if (raw != null) {
			raw.forEach(value -> values.add(toEnum(value, type, field)));
		}
		return values;
	}

	/** 입력값을 그대로 되돌려 주지 않고 허용 값만 알려 준다. */
	private static <E extends Enum<E>> E toEnum(String raw, Class<E> type, String field) {
		String allowed = field + " 값은 " + Arrays.toString(type.getEnumConstants()) + " 중 하나여야 합니다";
		if (raw == null) {
			throw new InvalidReviewException(allowed);
		}
		try {
			return Enum.valueOf(type, raw);
		}
		catch (IllegalArgumentException e) {
			throw new InvalidReviewException(allowed);
		}
	}


}
