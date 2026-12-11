package com.pawmap.review;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.pawmap.member.application.TokenIssuer;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 리뷰 통합 테스트용 회원·장소·토큰 준비. 실제로 커밋하므로 만든 행을 기억했다가 {@link #cleanUp()}에서 지운다
 * (리뷰가 남으면 place·member 외래 키 때문에 다른 테스트의 정리가 실패한다).
 */
public final class ReviewTestSupport {

	private final JdbcTemplate jdbcTemplate;

	private final TokenIssuer tokenIssuer;

	private final PlaceRepository placeRepository;

	private final TransactionTemplate transaction;

	private final List<Long> memberIds = new ArrayList<>();

	private final List<Long> placeIds = new ArrayList<>();

	public ReviewTestSupport(JdbcTemplate jdbcTemplate, TokenIssuer tokenIssuer, PlaceRepository placeRepository,
			PlatformTransactionManager transactionManager) {
		this.jdbcTemplate = jdbcTemplate;
		this.tokenIssuer = tokenIssuer;
		this.placeRepository = placeRepository;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/** 카카오 회원을 하나 넣고 ID를 돌려준다. */
	public long member(String nickname) {
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO member (provider, provider_user_id, nickname, role, status, joined_at)
				VALUES ('KAKAO', ?, ?, 'USER', 'ACTIVE', now())
				RETURNING id
				""", Long.class, "review-test-" + UUID.randomUUID(), nickname);
		memberIds.add(id);
		return id;
	}

	/** {@code Authorization} 헤더 값. */
	public String bearer(long memberId) {
		return "Bearer " + tokenIssuer.issueAccessToken(new MemberId(memberId), MemberRole.USER, 0, Instant.now());
	}

	/** 보이는(은퇴하지 않은) 장소를 저장하고 ID를 돌려준다. */
	public long place() {
		Long id = transaction.execute(status -> placeRepository
			.save(PlaceFixtures.place("리뷰 테스트 장소", null, new Location(37.5665, 126.9780), PetType.DOG))
			.id()
			.orElseThrow()
			.value());
		placeIds.add(id);
		return id;
	}

	/** 이름·위치를 정해 보이는 공공데이터(KTO) 장소를 저장한다. */
	public long place(String name, Location location) {
		Long id = transaction.execute(status -> placeRepository
			.save(PlaceFixtures.place(name, null, location, PetType.DOG))
			.id()
			.orElseThrow()
			.value());
		placeIds.add(id);
		return id;
	}

	/** 회원이 제보한(USER 근거만 있는) 보이는 장소를 저장한다. */
	public long userPlace(long submitterId) {
		Long id = transaction.execute(status -> placeRepository
			.save(Place.submit(new PlaceName("제보 장소"), PlaceCategory.CAFE, new Location(37.5665, 126.9780),
					PlaceFixtures.evidence(PetDataSource.USER, PlaceFixtures.uniqueRecordId(), PetType.DOG),
					submitterId))
			.id()
			.orElseThrow()
			.value());
		placeIds.add(id);
		return id;
	}

	/** 테스트 중 API 로 만들어진 장소도 정리 대상에 넣는다. */
	public long track(long placeId) {
		placeIds.add(placeId);
		return placeId;
	}

	/** 신고 누적으로 숨긴 것처럼 장소를 숨긴다. */
	public void hidePlace(long placeId) {
		jdbcTemplate.update("UPDATE place SET status = 'HIDDEN' WHERE id = ?", placeId);
	}

	public void retire(long placeId) {
		transaction.executeWithoutResult(status -> {
			Place place = placeRepository.findById(new PlaceId(placeId)).orElseThrow();
			place.retire();
			placeRepository.save(place);
		});
	}

	/** 신고 누적으로 숨긴 것처럼 리뷰를 숨긴다. */
	public void hideReview(long reviewId) {
		jdbcTemplate.update("UPDATE review SET hidden = true WHERE id = ?", reviewId);
	}

	public boolean isReviewHidden(long reviewId) {
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject("SELECT hidden FROM review WHERE id = ?", Boolean.class, reviewId));
	}

	public void cleanUp() {
		memberIds.forEach(id -> jdbcTemplate.update("DELETE FROM report WHERE reporter_id = ?", id));
		memberIds.forEach(id -> jdbcTemplate.update("DELETE FROM review WHERE member_id = ?", id));
		placeIds.forEach(id -> jdbcTemplate.update("DELETE FROM review WHERE place_id = ?", id));
		placeIds.forEach(id -> jdbcTemplate.update("DELETE FROM place WHERE id = ?", id));
		memberIds.forEach(id -> jdbcTemplate.update("DELETE FROM member WHERE id = ?", id));
		memberIds.clear();
		placeIds.clear();
	}

}
