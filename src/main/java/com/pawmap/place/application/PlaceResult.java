package com.pawmap.place.application;

import java.util.List;
import java.util.Optional;

import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.PetPolicy;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PetType;

/**
 * 장소 조회 결과. 도메인 객체를 바깥 계층에 노출하지 않기 위한 변환 결과다.
 * @param address 없으면 {@code null}
 * @param allowedPets 모든 근거의 합집합. enum 선언 순서로 정렬
 * @param petPolicies 출처별 동반 근거. verifiedOn 최신순
 * @param kakaoPlaceId 연결된 카카오 장소 ID. 못 찾았거나 아직 확인하지 않았으면 {@code null}
 * @param userSubmitted 근거가 모두 회원 제보인지
 * @param sizeAllowance 장소 단위 크기 값({@code SizeAllowance} 이름)
 * @param extraFeeStatus 장소 단위 요금 값({@code ExtraFeeStatus} 이름)
 */
public record PlaceResult(long id, String name, String category, String address, double lat, double lng,
		List<String> allowedPets, boolean petDedicated, List<PetPolicyResult> petPolicies, String kakaoPlaceId,
		boolean userSubmitted, String sizeAllowance, String extraFeeStatus) {

	static PlaceResult from(Place place) {
		Optional<PetPolicy> sizeBasis = place.sizeAllowanceBasis();
		Optional<PetPolicy> feeBasis = place.extraFeeStatusBasis();
		List<PetPolicyResult> policies = place.petPolicies()
			.stream()
			.map(p -> PetPolicyResult.from(p, sizeBasis.filter(p::equals).isPresent(),
					feeBasis.filter(p::equals).isPresent()))
			.toList();
		return new PlaceResult(place.id().orElseThrow().value(), place.name().value(), place.category().name(),
				place.address().map(Address::value).orElse(null), place.location().lat(), place.location().lng(),
				place.allowedPets().stream().map(PetType::name).toList(), place.isPetDedicated(), policies,
				place.kakaoPlaceId().map(KakaoPlaceId::value).orElse(null), place.isUserSubmittedOnly(),
				place.sizeAllowance().name(), place.extraFeeStatus().name());
	}

}
