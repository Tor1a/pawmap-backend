package com.pawmap.review.application;

import com.pawmap.review.domain.ReviewRepository;
import com.pawmap.review.domain.ReviewId;
import java.util.Optional;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.pawmap.member.application.MemberQueryService;
import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.review.domain.InvalidReviewException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공개 리뷰 목록·요약 조회. 장소 확인·목록·건수가 같은 스냅샷을 보도록 REPEATABLE READ 로 읽는다.
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReviewQueryService {

	static final int MAX_PAGE_SIZE = 50;

	private final ReviewQueries reviewQueries;

	private final PlaceQueryService placeQueryService;

	private final MemberQueryService memberQueryService;

	private final ReviewRepository reviewRepository;

	public ReviewQueryService(ReviewQueries reviewQueries, PlaceQueryService placeQueryService,
			MemberQueryService memberQueryService, ReviewRepository reviewRepository) {
		this.reviewQueries = reviewQueries;
		this.placeQueryService = placeQueryService;
		this.memberQueryService = memberQueryService;
		this.reviewRepository = reviewRepository;
	}

	/**
	 * 신고할 수 있는 리뷰(숨기지 않았고 장소가 보이는 리뷰)와 작성자. 아니면 비어 있다.
	 */
	public Optional<ReviewReportTarget> reportTarget(long reviewId) {
		if (reviewId <= 0) {
			return Optional.empty();
		}
		return reviewRepository.findById(new ReviewId(reviewId))
			.filter(review -> !review.isHidden())
			.filter(review -> placeQueryService.isVisible(review.placeId().value()))
			.map(review -> new ReviewReportTarget(reviewId, review.memberId().value()));
	}

	/**
	 * @throws ReviewPlaceNotFoundException 장소가 없거나 은퇴했을 때
	 * @throws InvalidReviewException page 가 음수이거나 size 가 1~50 이 아닐 때
	 */
	public ReviewPageResult list(long placeId, int page, int size) {
		if (page < 0) {
			throw new InvalidReviewException("page 는 0 이상이어야 합니다");
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw new InvalidReviewException("size 는 1 이상 " + MAX_PAGE_SIZE + " 이하여야 합니다");
		}
		requireVisible(placeId);
		List<ReviewRow> rows = reviewQueries.page(placeId, page, size);
		Set<Long> memberIds = rows.stream().map(ReviewRow::memberId).collect(Collectors.toSet());
		Map<Long, String> nicknames = memberIds.isEmpty() ? Map.of() : memberQueryService.nicknames(memberIds);
		List<ReviewResult> items = rows.stream()
			.map(row -> new ReviewResult(row.id(), row.placeId(),
					nicknames.getOrDefault(row.memberId(), ReviewService.UNKNOWN_NICKNAME), row.pets(), row.sizes(),
					row.visitedArea(), row.revisit(), row.comment(), row.createdAt(), row.updatedAt(),
					false))
			.toList();
		return new ReviewPageResult(items, page, size, reviewQueries.count(placeId));
	}

	/**
	 * @throws ReviewPlaceNotFoundException 장소가 없거나 은퇴했을 때
	 */
	public ReviewSummaryResult summary(long placeId) {
		requireVisible(placeId);
		return reviewQueries.summaries(Set.of(placeId)).getOrDefault(placeId, ReviewSummaryResult.empty());
	}

	/**
	 * 장소 목록·상세 응답에 붙일 요약. 장소 가시성은 호출한 쪽이 이미 확인했다고 본다. 리뷰가 없는 장소는 {@code empty()}.
	 */
	public Map<Long, ReviewSummaryResult> summaries(Set<Long> placeIds) {
		Map<Long, ReviewSummaryResult> result = new HashMap<>();
		if (!placeIds.isEmpty()) {
			result.putAll(reviewQueries.summaries(new HashSet<>(placeIds)));
		}
		placeIds.forEach(id -> result.putIfAbsent(id, ReviewSummaryResult.empty()));
		return result;
	}

	private void requireVisible(long placeId) {
		if (!placeQueryService.isVisible(placeId)) {
			throw new ReviewPlaceNotFoundException(placeId);
		}
	}

}
