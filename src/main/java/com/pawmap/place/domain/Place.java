package com.pawmap.place.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import org.hibernate.annotations.DynamicUpdate;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * 반려동물 동반 가능 장소 (애그리거트 루트).
 * <p>
 * 불변식
 * <ul>
 * <li>출처별 동반 근거({@link PetPolicyEvidence})가 최소 하나 있다. 공공데이터에서 빠져 근거가 사라질 장소는 삭제하지 않고 은퇴(RETIRED)시킨다.</li>
 * <li>같은 출처 레코드(source, sourceRecordId)의 근거는 하나뿐이다.</li>
 * <li>허용 반려동물은 모든 근거의 허용 반려동물 합집합이다. 반경 검색이 이 값을 쓰므로 근거가 바뀔 때마다 다시
 * 계산한다.</li>
 * <li>카카오 장소 ID 는 {@link KakaoLinkStatus#LINKED} 일 때만 있다. 확인 시각은 {@link KakaoLinkStatus#UNCHECKED} 가
 * 아닐 때만 있다.</li>
 * </ul>
 */
// 가져오기·카카오 연결과 신고 숨김이 동시에 일어나도 서로의 컬럼(status ↔ 나머지)을 덮어쓰지 않도록 바뀐 컬럼만 UPDATE 한다.
@DynamicUpdate
@Entity
@Table(name = "place")
public class Place {

	private static final Comparator<PetPolicy> LATEST_FIRST = Comparator.comparing(PetPolicy::verifiedOn)
		.reversed()
		.thenComparing(PetPolicy::source)
		.thenComparing(p -> p.sourceRecordId().value());

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Embedded
	private PlaceName name;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 30)
	private PlaceCategory category;

	@Embedded
	private Address address;

	@Embedded
	private Location location;

	@Column(name = "pet_dedicated", nullable = false)
	private boolean petDedicated;

	/** 모든 근거의 허용 반려동물 합집합 (반경 검색용으로 저장해 둔 계산 결과) */
	@ElementCollection
	@CollectionTable(name = "place_allowed_pet", joinColumns = @JoinColumn(name = "place_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "pet_type", nullable = false, length = 10)
	private Set<PetType> allowedPets = new HashSet<>();

	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
	@JoinColumn(name = "place_id", nullable = false, updatable = false)
	private Set<PetPolicyEvidence> evidences = new HashSet<>();

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	private PlaceStatus status = PlaceStatus.ACTIVE;

	/** 제보한 회원 ID. 공공데이터로 생긴 장소는 없다 */
	@Column(name = "submitted_by")
	private Long submittedBy;

	@Enumerated(EnumType.STRING)
	@Column(name = "kakao_link_status", nullable = false, length = 20)
	private KakaoLinkStatus kakaoLinkStatus = KakaoLinkStatus.UNCHECKED;

	/** {@link KakaoLinkStatus#LINKED} 일 때만 있다 */
	@Embedded
	private KakaoPlaceId kakaoPlaceId;

	/** 카카오에서 마지막으로 찾아본 시각. {@link KakaoLinkStatus#UNCHECKED} 면 없다 */
	@Column(name = "kakao_checked_at")
	private Instant kakaoCheckedAt;

	protected Place() {
	}

	private Place(PlaceName name, PlaceCategory category, Address address, Location location, boolean petDedicated,
			Collection<PetPolicyEvidence> evidences) {
		this.name = Objects.requireNonNull(name, "name");
		this.category = Objects.requireNonNull(category, "category");
		this.address = address;
		this.location = Objects.requireNonNull(location, "location");
		this.petDedicated = petDedicated;
		if (evidences == null || evidences.isEmpty()) {
			throw new IllegalArgumentException("반려동물 동반 근거는 최소 하나 이상이어야 합니다");
		}
		for (PetPolicyEvidence evidence : evidences) {
			Objects.requireNonNull(evidence, "evidence");
			if (findEvidence(evidence.source(), evidence.sourceRecordId()).isPresent()) {
				throw new IllegalArgumentException(
						"같은 출처 레코드의 근거가 중복됩니다: " + evidence.source() + "/" + evidence.sourceRecordId().value());
			}
			this.evidences.add(evidence.copy());
		}
		recalculateAllowedPets();
	}

	/**
	 * 새 장소를 등록한다. 반려동물 동반 장소이므로 동반 근거가 최소 하나 있어야 한다.
	 * @param address 없으면 {@code null}
	 * @param petDedicated 애견카페처럼 반려동물 전용 장소인지
	 * @param evidences 출처 레코드(source, sourceRecordId)가 서로 달라야 한다
	 */
	public static Place register(PlaceName name, PlaceCategory category, Address address, Location location,
			boolean petDedicated, Collection<PetPolicyEvidence> evidences) {
		return new Place(name, category, address, location, petDedicated, evidences);
	}

	/**
	 * 회원이 제보한 장소를 만든다. 주소는 없고 반려동물 전용 장소가 아니다.
	 * @param userEvidence 출처가 {@link PetDataSource#USER} 인 근거
	 * @param submittedBy 제보한 회원 ID
	 */
	public static Place submit(PlaceName name, PlaceCategory category, Location location, PetPolicyEvidence userEvidence,
			long submittedBy) {
		Objects.requireNonNull(userEvidence, "userEvidence");
		if (userEvidence.source() != PetDataSource.USER) {
			throw new IllegalArgumentException("제보 장소의 근거는 USER 출처여야 합니다: " + userEvidence.source());
		}
		if (submittedBy <= 0) {
			throw new IllegalArgumentException("제보자 ID 는 양수여야 합니다: " + submittedBy);
		}
		Place place = new Place(name, category, null, location, false, List.of(userEvidence));
		place.submittedBy = submittedBy;
		return place;
	}

	/**
	 * 출처의 동반 근거를 반영한다. 같은 출처 레코드의 근거가 이미 있으면 새 내용으로 바꾸고, 없으면 추가한다.
	 */
	public void applyEvidence(PetPolicyEvidence evidence) {
		Objects.requireNonNull(evidence, "evidence");
		findEvidence(evidence.source(), evidence.sourceRecordId()).ifPresentOrElse(
				existing -> existing.updateFrom(evidence), () -> this.evidences.add(evidence.copy()));
		recalculateAllowedPets();
	}

	/**
	 * 출처 레코드의 근거를 제거한다.
	 * <p>
	 * 근거가 모두 사라진 장소는 존재할 수 없으므로 마지막 근거는 제거할 수 없다. 호출하는 쪽은
	 * {@link #isOnlyEvidence} 로 먼저 확인하고, 마지막 근거라면 장소를 은퇴시킨다({@link #retire}).
	 * @throws IllegalArgumentException 해당 근거가 없을 때
	 * @throws IllegalStateException 마지막 근거일 때
	 */
	public void removeEvidence(PetDataSource source, SourceRecordId sourceRecordId) {
		PetPolicyEvidence target = findEvidence(source, sourceRecordId).orElseThrow(
				() -> new IllegalArgumentException("근거가 없습니다: " + source + "/" + sourceRecordId.value()));
		if (evidences.size() == 1) {
			throw new IllegalStateException("마지막 근거는 제거할 수 없습니다. 근거가 모두 사라진 장소는 은퇴시켜야 합니다");
		}
		evidences.remove(target);
		recalculateAllowedPets();
	}

	/**
	 * 장소를 은퇴시킨다. 근거는 그대로 둔다(되살릴 때 쓰이는 "남은 근거").
	 * @throws IllegalStateException 이미 은퇴했을 때
	 */
	public void retire() {
		if (status == PlaceStatus.RETIRED) {
			throw new IllegalStateException("이미 은퇴한 장소입니다");
		}
		this.status = PlaceStatus.RETIRED;
	}

	/**
	 * 은퇴한 장소를 되살린다. 같은 레코드의 근거가 남아 있으면 그 근거를 새 내용으로 갱신하고 같은 출처의 다른 남은
	 * 근거는 지운다. 없으면 같은 출처의 남은 근거만 지우고 새 근거를 더한다. 다른 출처의 남은 근거는 그 출처가 다음에
	 * 레코드 ID 로 다시 붙거나 정리할 수 있도록 남겨 둔다.
	 * @throws IllegalStateException 은퇴한 장소가 아닐 때
	 */
	public void revive(PetPolicyEvidence evidence) {
		Objects.requireNonNull(evidence, "evidence");
		if (status != PlaceStatus.RETIRED) {
			throw new IllegalStateException("은퇴한 장소만 되살릴 수 있습니다");
		}
		findEvidence(evidence.source(), evidence.sourceRecordId()).ifPresentOrElse(existing -> {
			evidences.removeIf(e -> e != existing && e.source() == evidence.source());
			existing.updateFrom(evidence);
		}, () -> {
			evidences.removeIf(e -> e.source() == evidence.source());
			evidences.add(evidence.copy());
		});
		this.status = PlaceStatus.ACTIVE;
		recalculateAllowedPets();
	}

	/**
	 * 은퇴한 장소를 회원 제보로 되살린다. 제보자가 없던 장소(공공데이터로 생긴 장소)면 이 회원을 제보자로 기록한다 — 남은
	 * 공공 근거가 나중에 빠져 제보 근거만 남아도 신고·자기 제보 확인이 되도록.
	 * @param userEvidence 출처가 {@link PetDataSource#USER} 인 근거
	 * @throws IllegalStateException 은퇴한 장소가 아닐 때
	 */
	public void reviveBySubmission(PetPolicyEvidence userEvidence, long submittedBy) {
		Objects.requireNonNull(userEvidence, "userEvidence");
		if (userEvidence.source() != PetDataSource.USER) {
			throw new IllegalArgumentException("제보 근거는 USER 출처여야 합니다: " + userEvidence.source());
		}
		if (submittedBy <= 0) {
			throw new IllegalArgumentException("제보자 ID 는 양수여야 합니다: " + submittedBy);
		}
		revive(userEvidence);
		if (this.submittedBy == null) {
			this.submittedBy = submittedBy;
		}
	}

	/**
	 * 신고가 쌓인 장소를 숨긴다. 이미 숨겼거나 은퇴한 장소는 그대로 둔다(같은 이벤트가 다시 와도 무해하게).
	 */
	public void hide() {
		if (status == PlaceStatus.ACTIVE) {
			this.status = PlaceStatus.HIDDEN;
		}
	}

	public boolean isActive() {
		return status == PlaceStatus.ACTIVE;
	}

	public boolean isHidden() {
		return status == PlaceStatus.HIDDEN;
	}

	/**
	 * 제보한 회원 ID. 공공데이터로 생긴 장소는 비어 있다.
	 */
	public OptionalLong submittedBy() {
		return submittedBy == null ? OptionalLong.empty() : OptionalLong.of(submittedBy);
	}

	/**
	 * 근거가 모두 회원 제보인지 (공공데이터 근거가 하나도 없는지).
	 */
	public boolean isUserSubmittedOnly() {
		return evidences.stream().allMatch(e -> e.source() == PetDataSource.USER);
	}

	public boolean isRetired() {
		return status == PlaceStatus.RETIRED;
	}

	public PlaceStatus status() {
		return status;
	}

	/**
	 * 이 출처 레코드의 근거가 있는지.
	 */
	public boolean hasEvidence(PetDataSource source, SourceRecordId sourceRecordId) {
		return findEvidence(source, sourceRecordId).isPresent();
	}

	/**
	 * 이 출처 레코드의 근거가 장소의 유일한 근거인지. {@code true} 면 그 근거를 없앨 때 장소를 은퇴시켜야 한다.
	 */
	public boolean isOnlyEvidence(PetDataSource source, SourceRecordId sourceRecordId) {
		return evidences.size() == 1 && hasEvidence(source, sourceRecordId);
	}

	/**
	 * 이 출처의 근거가 하나라도 있는지.
	 */
	public boolean hasEvidenceFrom(PetDataSource source) {
		return hasEvidenceFromExcept(source, Set.of());
	}

	/**
	 * 주어진 레코드를 빼고도 이 출처의 근거가 남는지. 예를 들어 이번 가져오기에서 지워질 레코드를 빼면, 가져오기가 끝난
	 * 뒤에도 이 출처의 근거가 남는지 알 수 있다.
	 * @param excludedRecordIds 세지 않을 이 출처의 레코드
	 */
	public boolean hasEvidenceFromExcept(PetDataSource source, Set<SourceRecordId> excludedRecordIds) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(excludedRecordIds, "excludedRecordIds");
		return evidences.stream()
			.anyMatch(e -> e.isFrom(source) && !excludedRecordIds.contains(e.sourceRecordId()));
	}

	/**
	 * 찾은 카카오 장소를 연결한다. 이미 확인한 장소도 새 결과로 덮어쓴다.
	 */
	public void linkKakaoPlace(KakaoPlaceId kakaoPlaceId, Instant checkedAt) {
		Objects.requireNonNull(kakaoPlaceId, "kakaoPlaceId");
		Objects.requireNonNull(checkedAt, "checkedAt");
		this.kakaoLinkStatus = KakaoLinkStatus.LINKED;
		this.kakaoPlaceId = kakaoPlaceId;
		this.kakaoCheckedAt = checkedAt;
	}

	/**
	 * 카카오에서 맞는 장소를 찾지 못했음을 기록한다. 연결된 카카오 장소가 있었다면 지운다.
	 */
	public void markKakaoPlaceNotFound(Instant checkedAt) {
		Objects.requireNonNull(checkedAt, "checkedAt");
		this.kakaoLinkStatus = KakaoLinkStatus.NOT_FOUND;
		this.kakaoPlaceId = null;
		this.kakaoCheckedAt = checkedAt;
	}

	private Optional<PetPolicyEvidence> findEvidence(PetDataSource source, SourceRecordId sourceRecordId) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(sourceRecordId, "sourceRecordId");
		return evidences.stream().filter(e -> e.isFrom(source, sourceRecordId)).findFirst();
	}

	/**
	 * 저장된 집합을 통째로 바꾸지 않고 차이만 반영해, 바뀌지 않은 행을 다시 쓰지 않게 한다.
	 */
	private void recalculateAllowedPets() {
		Set<PetType> union = EnumSet.noneOf(PetType.class);
		evidences.forEach(e -> union.addAll(e.allowedPets()));
		allowedPets.retainAll(union);
		allowedPets.addAll(union);
	}

	public boolean allows(PetType petType) {
		return allowedPets.contains(petType);
	}

	/**
	 * 저장 전에는 비어 있다.
	 */
	public Optional<PlaceId> id() {
		return Optional.ofNullable(id).map(PlaceId::new);
	}

	public PlaceName name() {
		return name;
	}

	public PlaceCategory category() {
		return category;
	}

	public Optional<Address> address() {
		return Optional.ofNullable(address);
	}

	public Location location() {
		return location;
	}

	public boolean isPetDedicated() {
		return petDedicated;
	}

	public KakaoLinkStatus kakaoLinkStatus() {
		return kakaoLinkStatus;
	}

	/**
	 * {@link KakaoLinkStatus#LINKED} 일 때만 있다.
	 */
	public Optional<KakaoPlaceId> kakaoPlaceId() {
		return Optional.ofNullable(kakaoPlaceId);
	}

	/**
	 * 카카오에서 마지막으로 찾아본 시각. {@link KakaoLinkStatus#UNCHECKED} 면 비어 있다.
	 */
	public Optional<Instant> kakaoCheckedAt() {
		return Optional.ofNullable(kakaoCheckedAt);
	}

	/**
	 * 허용 반려동물 (모든 근거의 합집합, enum 선언 순서로 정렬된 읽기 전용 집합).
	 * <p>
	 * 등록할 때는 최소 하나가 필요하지만, SQL 로 직접 넣은 데이터는 비어 있을 수 있다. {@code EnumSet.copyOf} 는 빈
	 * 컬렉션에 예외를 던지므로 쓰지 않는다.
	 */
	public Set<PetType> allowedPets() {
		EnumSet<PetType> sorted = EnumSet.noneOf(PetType.class);
		sorted.addAll(allowedPets);
		return Collections.unmodifiableSet(sorted);
	}

	/**
	 * 출처별 동반 근거의 스냅샷 (verifiedOn 최신순, 같으면 출처·원본 레코드 ID 순). 읽기 전용이다.
	 * <p>
	 * 내부 엔티티를 내보내지 않으므로 근거는 {@link #applyEvidence}, {@link #removeEvidence} 로만 바뀐다.
	 */
	public List<PetPolicy> petPolicies() {
		return evidences.stream().map(PetPolicyEvidence::toPolicy).sorted(LATEST_FIRST).toList();
	}

	/**
	 * 장소가 받아 주는 개 크기. 근거가 여럿이면 가장 좁은 값이고 확인 안 됨 근거는 비교에서 뺀다. 모든 근거가 확인 안 됨이거나
	 * 근거가 없으면 {@link SizeAllowance#UNKNOWN}.
	 */
	public SizeAllowance sizeAllowance() {
		return petPolicies().stream()
			.map(PetPolicy::sizeAllowance)
			.reduce(SizeAllowance.UNKNOWN, SizeAllowance::narrowerOf);
	}

	/**
	 * 장소의 추가 요금 여부. 근거가 여럿이면 하나라도 있음이면 있음, 확인 안 됨을 뺀 나머지가 모두 없음이면 없음.
	 */
	public ExtraFeeStatus extraFeeStatus() {
		return petPolicies().stream()
			.map(PetPolicy::extraFeeStatus)
			.reduce(ExtraFeeStatus.UNKNOWN, ExtraFeeStatus::combine);
	}

	/**
	 * {@link #sizeAllowance()} 를 정한 근거. 같은 값을 낸 근거 중 {@link #petPolicies()} 순서로 첫 근거이며, 값이
	 * {@link SizeAllowance#UNKNOWN} 이면 비어 있다.
	 */
	public Optional<PetPolicy> sizeAllowanceBasis() {
		SizeAllowance value = sizeAllowance();
		if (value == SizeAllowance.UNKNOWN) {
			return Optional.empty();
		}
		return petPolicies().stream().filter(p -> p.sizeAllowance() == value).findFirst();
	}

	/**
	 * {@link #extraFeeStatus()} 를 정한 근거. 규칙은 {@link #sizeAllowanceBasis()} 와 같다.
	 */
	public Optional<PetPolicy> extraFeeStatusBasis() {
		ExtraFeeStatus value = extraFeeStatus();
		if (value == ExtraFeeStatus.UNKNOWN) {
			return Optional.empty();
		}
		return petPolicies().stream().filter(p -> p.extraFeeStatus() == value).findFirst();
	}

}
