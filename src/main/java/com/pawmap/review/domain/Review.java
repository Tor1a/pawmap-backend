package com.pawmap.review.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.Column;
import org.hibernate.annotations.DynamicUpdate;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 장소 리뷰 (애그리거트 루트). 회원 한 명이 장소 하나에 리뷰 하나를 쓴다 (유일성은 저장소 제약).
 * 다른 애그리거트(장소, 회원)는 ID로만 참조한다.
 */
// 작성자 수정과 신고 숨김이 동시에 일어나도 서로의 컬럼(본문 ↔ hidden)을 덮어쓰지 않도록 바뀐 컬럼만 UPDATE 한다.
@DynamicUpdate
@Entity
@Table(name = "review")
public class Review {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "place_id", nullable = false, updatable = false)
	private long placeId;

	@Column(name = "member_id", nullable = false, updatable = false)
	private long memberId;

	@Column(name = "with_dog", nullable = false)
	private boolean withDog;

	@Column(name = "with_cat", nullable = false)
	private boolean withCat;

	@Column(name = "size_small", nullable = false)
	private boolean sizeSmall;

	@Column(name = "size_medium", nullable = false)
	private boolean sizeMedium;

	@Column(name = "size_large", nullable = false)
	private boolean sizeLarge;

	@Enumerated(EnumType.STRING)
	@Column(name = "visited_area", nullable = false, length = 16)
	private VisitedArea visitedArea;

	@Column(name = "revisit", nullable = false)
	private boolean revisit;

	@Column(name = "comment", length = ReviewComment.MAX_LENGTH)
	private String comment;

	/** 신고가 쌓여 숨겼는지. 숨긴 리뷰는 작성자에게만 보인다 */
	@Column(name = "hidden", nullable = false)
	private boolean hidden;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Review() {
	}

	private Review(PlaceId placeId, MemberId memberId, ReviewChecks checks, ReviewComment comment, Instant now) {
		this.placeId = Objects.requireNonNull(placeId, "placeId").value();
		this.memberId = Objects.requireNonNull(memberId, "memberId").value();
		Objects.requireNonNull(now, "now");
		apply(checks, comment);
		this.createdAt = now;
		this.updatedAt = now;
	}

	public static Review write(PlaceId placeId, MemberId memberId, ReviewChecks checks, ReviewComment comment,
			Instant now) {
		return new Review(placeId, memberId, checks, comment, now);
	}

	/** 체크 항목과 한줄평을 통째로 바꾼다 (comment 가 null 이면 한줄평을 지운다). */
	public void edit(ReviewChecks checks, ReviewComment comment, Instant now) {
		Objects.requireNonNull(now, "now");
		apply(checks, comment);
		this.updatedAt = now;
	}

	/** 신고가 쌓인 리뷰를 숨긴다. 이미 숨겼으면 그대로 둔다(같은 이벤트가 다시 와도 무해하게). 수정해도 숨김은 유지된다. */
	public void hide() {
		this.hidden = true;
	}

	public boolean isHidden() {
		return hidden;
	}

	public boolean isWrittenBy(MemberId candidate) {
		return candidate != null && candidate.value() == memberId;
	}

	private void apply(ReviewChecks checks, ReviewComment comment) {
		Objects.requireNonNull(checks, "checks");
		this.withDog = checks.pets().contains(PetType.DOG);
		this.withCat = checks.pets().contains(PetType.CAT);
		this.sizeSmall = checks.sizes().contains(PetSize.SMALL);
		this.sizeMedium = checks.sizes().contains(PetSize.MEDIUM);
		this.sizeLarge = checks.sizes().contains(PetSize.LARGE);
		this.visitedArea = checks.visitedArea();
		this.revisit = checks.revisit();
		this.comment = comment == null ? null : comment.value();
	}

	public Optional<ReviewId> id() {
		return Optional.ofNullable(id).map(ReviewId::new);
	}

	public PlaceId placeId() {
		return new PlaceId(placeId);
	}

	public MemberId memberId() {
		return new MemberId(memberId);
	}

	public ReviewChecks checks() {
		Set<PetType> pets = EnumSet.noneOf(PetType.class);
		if (withDog) {
			pets.add(PetType.DOG);
		}
		if (withCat) {
			pets.add(PetType.CAT);
		}
		Set<PetSize> sizes = EnumSet.noneOf(PetSize.class);
		if (sizeSmall) {
			sizes.add(PetSize.SMALL);
		}
		if (sizeMedium) {
			sizes.add(PetSize.MEDIUM);
		}
		if (sizeLarge) {
			sizes.add(PetSize.LARGE);
		}
		return new ReviewChecks(pets, sizes, visitedArea, revisit);
	}

	public Optional<ReviewComment> comment() {
		return Optional.ofNullable(comment).map(ReviewComment::new);
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}

}
