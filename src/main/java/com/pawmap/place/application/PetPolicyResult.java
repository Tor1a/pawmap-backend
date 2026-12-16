package com.pawmap.place.application;

import java.time.LocalDate;
import java.util.List;

import com.pawmap.place.domain.PetPolicy;
import com.pawmap.place.domain.PetType;

/**
 * 출처 하나가 밝힌 반려동물 동반 정보.
 * @param source {@code KTO} 또는 {@code KCISA}
 * @param scope {@code ALL_AREAS}, {@code PARTIAL}, {@code UNKNOWN}
 * @param allowedPets enum 선언 순서로 정렬
 * @param sizeLimit 원문. 없으면 {@code null} (conditions, extraFee 도 같다)
 * @param decidesSize 이 근거가 장소의 크기 값을 정했는지
 * @param decidesExtraFee 이 근거가 장소의 요금 값을 정했는지
 */
public record PetPolicyResult(String source, String scope, List<String> allowedPets, String sizeLimit,
		String conditions, String extraFee, LocalDate verifiedOn, boolean decidesSize, boolean decidesExtraFee) {

	static PetPolicyResult from(PetPolicy policy, boolean decidesSize, boolean decidesExtraFee) {
		return new PetPolicyResult(policy.source().name(), policy.scope().name(),
				policy.allowedPets().stream().map(PetType::name).toList(), policy.sizeLimit().orElse(null),
				policy.conditions().orElse(null), policy.extraFee().orElse(null), policy.verifiedOn(), decidesSize,
				decidesExtraFee);
	}

}
