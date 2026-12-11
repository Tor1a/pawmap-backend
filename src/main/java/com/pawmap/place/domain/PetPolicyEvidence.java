package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * 한 출처가 밝힌 장소의 반려동물 동반 근거 ({@link Place} 애그리거트 내부 엔티티).
 * <p>
 * 장소에 붙인 뒤에는 {@link Place} 를 통해서만 바꾼다. 문장 필드(크기 제한·제한 사항·추가 요금)는 출처의 원문에서 앞뒤
 * 공백만 제거해 담는다.
 */
@Entity
@Table(name = "place_pet_evidence")
public class PetPolicyEvidence {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "source", nullable = false, length = 10)
	private PetDataSource source;

	@Embedded
	private SourceRecordId sourceRecordId;

	@ElementCollection
	@CollectionTable(name = "place_pet_evidence_pet", joinColumns = @JoinColumn(name = "evidence_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "pet_type", nullable = false, length = 10)
	private Set<PetType> allowedPets = new HashSet<>();

	@Enumerated(EnumType.STRING)
	@Column(name = "scope", nullable = false, length = 20)
	private AccompanyScope scope;

	@Column(name = "size_limit", columnDefinition = "text")
	private String sizeLimit;

	@Column(name = "conditions", columnDefinition = "text")
	private String conditions;

	@Column(name = "extra_fee", columnDefinition = "text")
	private String extraFee;

	@Column(name = "verified_on", nullable = false)
	private LocalDate verifiedOn;

	protected PetPolicyEvidence() {
	}

	private PetPolicyEvidence(PetDataSource source, SourceRecordId sourceRecordId, Set<PetType> allowedPets,
			AccompanyScope scope, String sizeLimit, String conditions, String extraFee, LocalDate verifiedOn) {
		this.source = Objects.requireNonNull(source, "source");
		this.sourceRecordId = Objects.requireNonNull(sourceRecordId, "sourceRecordId");
		this.allowedPets = new HashSet<>(requireAtLeastOnePet(allowedPets));
		this.scope = Objects.requireNonNull(scope, "scope");
		this.sizeLimit = blankToNull(sizeLimit);
		this.conditions = blankToNull(conditions);
		this.extraFee = blankToNull(extraFee);
		this.verifiedOn = Objects.requireNonNull(verifiedOn, "verifiedOn");
	}

	/**
	 * 출처가 밝힌 동반 근거를 만든다. 동반 가능하다는 근거이므로 허용 반려동물이 최소 하나 있어야 한다.
	 * @param sizeLimit 크기 제한 원문. 없거나 공백뿐이면 {@code null} 로 저장한다 (conditions, extraFee 도 같다)
	 * @param verifiedOn 출처가 이 정보를 작성·수정한 날짜
	 */
	public static PetPolicyEvidence of(PetDataSource source, SourceRecordId sourceRecordId, Set<PetType> allowedPets,
			AccompanyScope scope, String sizeLimit, String conditions, String extraFee, LocalDate verifiedOn) {
		return new PetPolicyEvidence(source, sourceRecordId, allowedPets, scope, sizeLimit, conditions, extraFee,
				verifiedOn);
	}

	/**
	 * 회원 제보 근거를 만든다. 동반 범위는 제보한 동반 구역에서 정하고, 크기·조건·요금 문구는 없다.
	 * @param verifiedOn 제보 날짜
	 */
	public static PetPolicyEvidence userSubmitted(SourceRecordId sourceRecordId, Set<PetType> allowedPets,
			SubmittedVisitArea visitArea, LocalDate verifiedOn) {
		Objects.requireNonNull(visitArea, "visitArea");
		return of(PetDataSource.USER, sourceRecordId, allowedPets, visitArea.scope(), null, null, null, verifiedOn);
	}

	private static Set<PetType> requireAtLeastOnePet(Set<PetType> pets) {
		if (pets == null || pets.isEmpty()) {
			throw new IllegalArgumentException("근거의 허용 반려동물은 최소 하나 이상이어야 합니다");
		}
		if (pets.stream().anyMatch(Objects::isNull)) { // Set.of().contains(null)은 NPE를 던지므로 stream으로 검사
			throw new IllegalArgumentException("근거의 허용 반려동물에 null이 포함될 수 없습니다");
		}
		return pets;
	}

	private static String blankToNull(String text) {
		return (text == null || text.isBlank()) ? null : text.strip();
	}

	/**
	 * 같은 내용의 새 엔티티. 호출자가 넘긴 인스턴스를 애그리거트 안에 그대로 두지 않기 위해 쓴다.
	 */
	PetPolicyEvidence copy() {
		return new PetPolicyEvidence(source, sourceRecordId, allowedPets, scope, sizeLimit, conditions, extraFee,
				verifiedOn);
	}

	/**
	 * 읽기용 불변 스냅샷. 애그리거트 바깥에는 엔티티 대신 이 값을 내보낸다.
	 */
	PetPolicy toPolicy() {
		return new PetPolicy(source, sourceRecordId, allowedPets, scope, sizeLimit(), conditions(), extraFee(),
				verifiedOn);
	}

	/**
	 * 같은 출처 레코드에서 온 근거인지.
	 */
	boolean isFrom(PetDataSource source, SourceRecordId sourceRecordId) {
		return this.source == source && this.sourceRecordId.equals(sourceRecordId);
	}

	/**
	 * 이 출처에서 온 근거인지.
	 */
	boolean isFrom(PetDataSource source) {
		return this.source == source;
	}

	/**
	 * 같은 출처 레코드의 새 내용으로 바꾼다. 행을 지우고 새로 넣으면 (source, source_record_id) 유니크 제약과 충돌하므로
	 * 기존 엔티티를 고친다.
	 */
	void updateFrom(PetPolicyEvidence newer) {
		if (!isFrom(newer.source, newer.sourceRecordId)) {
			throw new IllegalArgumentException("다른 출처 레코드의 근거로 바꿀 수 없습니다");
		}
		this.allowedPets.retainAll(newer.allowedPets);
		this.allowedPets.addAll(newer.allowedPets);
		this.scope = newer.scope;
		this.sizeLimit = newer.sizeLimit;
		this.conditions = newer.conditions;
		this.extraFee = newer.extraFee;
		this.verifiedOn = newer.verifiedOn;
	}

	public PetDataSource source() {
		return source;
	}

	public SourceRecordId sourceRecordId() {
		return sourceRecordId;
	}

	/**
	 * 허용 반려동물 (enum 선언 순서로 정렬된 읽기 전용 집합).
	 */
	public Set<PetType> allowedPets() {
		EnumSet<PetType> sorted = EnumSet.noneOf(PetType.class);
		sorted.addAll(allowedPets);
		return Collections.unmodifiableSet(sorted);
	}

	public AccompanyScope scope() {
		return scope;
	}

	public Optional<String> sizeLimit() {
		return Optional.ofNullable(sizeLimit);
	}

	public Optional<String> conditions() {
		return Optional.ofNullable(conditions);
	}

	public Optional<String> extraFee() {
		return Optional.ofNullable(extraFee);
	}

	public LocalDate verifiedOn() {
		return verifiedOn;
	}

}
