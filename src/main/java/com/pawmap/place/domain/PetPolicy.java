package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 장소의 동반 근거 하나를 읽기 위한 불변 스냅샷 (값 객체).
 * <p>
 * {@link Place#petPolicies()} 는 내부 엔티티({@link PetPolicyEvidence}) 대신 이 값을 돌려준다. 그래서 근거는
 * {@link Place} 의 메서드로만 바뀌고, 허용 반려동물 합집합이 근거와 어긋날 수 없다.
 * @param allowedPets enum 선언 순서로 정렬된 읽기 전용 집합
 * @param sizeLimit 크기 제한 원문(앞뒤 공백 제거). conditions, extraFee 도 같다
 */
public record PetPolicy(PetDataSource source, SourceRecordId sourceRecordId, Set<PetType> allowedPets,
		AccompanyScope scope, Optional<String> sizeLimit, Optional<String> conditions, Optional<String> extraFee,
		LocalDate verifiedOn) {

	public PetPolicy {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(sourceRecordId, "sourceRecordId");
		Objects.requireNonNull(scope, "scope");
		Objects.requireNonNull(sizeLimit, "sizeLimit");
		Objects.requireNonNull(conditions, "conditions");
		Objects.requireNonNull(extraFee, "extraFee");
		Objects.requireNonNull(verifiedOn, "verifiedOn");
		EnumSet<PetType> sorted = EnumSet.noneOf(PetType.class);
		sorted.addAll(Objects.requireNonNull(allowedPets, "allowedPets"));
		allowedPets = Collections.unmodifiableSet(sorted);
	}

	/**
	 * 이 근거가 밝힌 크기 허용 범위. 크기 원문과 조건 원문을 함께 본다({@link SizeAllowanceRule}).
	 */
	public SizeAllowance sizeAllowance() {
		return SizeAllowanceRule.classify(sizeLimit, conditions);
	}

	/**
	 * 이 근거가 밝힌 추가 요금 여부. 요금 원문과 조건·크기 원문을 함께 본다({@link ExtraFeeRule}).
	 */
	public ExtraFeeStatus extraFeeStatus() {
		return ExtraFeeRule.classify(extraFee, conditions, sizeLimit);
	}

}
