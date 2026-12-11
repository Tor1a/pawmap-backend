package com.pawmap.place.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static com.pawmap.place.domain.PlaceFixtures.evidence;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaceTest {

	private static final PlaceName NAME = new PlaceName("멍멍 카페");

	private static final Location SEOUL = new Location(37.5665, 126.9780);

	private static final SourceRecordId KTO_ID = new SourceRecordId("126508");

	private static Place register(PetPolicyEvidence... evidences) {
		return Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, false, List.of(evidences));
	}

	@Test
	void 허용한_반려동물만_allows가_true() {
		Place place = register(evidence(PetType.DOG));

		assertThat(place.allows(PetType.DOG)).isTrue();
		assertThat(place.allows(PetType.CAT)).isFalse();
	}

	@Test
	void 근거가_없으면_등록할_수_없다() {
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, false, List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, false, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 근거에_null이_있으면_등록할_수_없다() {
		List<PetPolicyEvidence> withNull = new ArrayList<>();
		withNull.add(evidence(PetType.DOG));
		withNull.add(null);

		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, false, withNull))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	void 같은_출처_레코드의_근거가_중복되면_등록할_수_없다() {
		assertThatThrownBy(() -> register(evidence(PetDataSource.KTO, "126508", PetType.DOG),
				evidence(PetDataSource.KTO, "126508", PetType.CAT)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 출처가_다르면_원본_레코드_ID가_같아도_다른_근거다() {
		Place place = register(evidence(PetDataSource.KTO, "1", PetType.DOG),
				evidence(PetDataSource.KCISA, "1", PetType.DOG));

		assertThat(place.petPolicies()).hasSize(2);
	}

	@Test
	void 필수값이_없으면_등록할_수_없다() {
		List<PetPolicyEvidence> dog = List.of(evidence(PetType.DOG));
		assertThatThrownBy(() -> Place.register(null, PlaceCategory.CAFE, null, SEOUL, false, dog))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Place.register(NAME, null, null, SEOUL, false, dog))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, null, false, dog))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	void 주소는_선택이다() {
		Place withoutAddress = register(evidence(PetType.DOG));
		Place withAddress = Place.register(NAME, PlaceCategory.PARK, new Address("서울 중구 세종대로 110"), SEOUL, false,
				List.of(evidence(PetType.DOG)));

		assertThat(withoutAddress.address()).isEmpty();
		assertThat(withAddress.address()).contains(new Address("서울 중구 세종대로 110"));
	}

	@Test
	void 반려동물_전용_여부를_가진다() {
		Place dedicated = Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, true, List.of(evidence(PetType.DOG)));

		assertThat(dedicated.isPetDedicated()).isTrue();
		assertThat(register(evidence(PetType.DOG)).isPetDedicated()).isFalse();
	}

	@Test
	void 등록_직후에는_id가_없다() {
		assertThat(register(evidence(PetType.DOG)).id()).isEmpty();
	}

	@Test
	void 허용_반려동물은_모든_근거의_합집합이다() {
		Place place = register(evidence(PetType.DOG), evidence(PetType.CAT));

		assertThat(place.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
	}

	@Test
	void 허용_반려동물은_정렬된_읽기_전용_집합이다() {
		Place place = register(evidence(PetType.CAT, PetType.DOG));

		assertThat(place.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		assertThatThrownBy(() -> place.allowedPets().add(PetType.DOG))
			.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void 새_출처_레코드의_근거를_반영하면_추가되고_합집합이_넓어진다() {
		Place place = register(evidence(PetType.DOG));

		place.applyEvidence(evidence(PetDataSource.KTO, "126508", PetType.CAT));

		assertThat(place.petPolicies()).hasSize(2);
		assertThat(place.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		assertThat(place.hasEvidence(PetDataSource.KTO, KTO_ID)).isTrue();
	}

	@Test
	void 같은_출처_레코드의_근거를_반영하면_교체되고_합집합이_다시_계산된다() {
		Place place = register(evidence(PetDataSource.KTO, "126508", PetType.DOG, PetType.CAT));
		PetPolicyEvidence newer = PetPolicyEvidence.of(PetDataSource.KTO, KTO_ID, Set.of(PetType.DOG),
				AccompanyScope.PARTIAL, "소형견", "목줄 착용", "5000원", LocalDate.of(2025, 1, 1));

		place.applyEvidence(newer);

		assertThat(place.petPolicies()).singleElement().satisfies(e -> {
			assertThat(e.allowedPets()).containsExactly(PetType.DOG);
			assertThat(e.scope()).isEqualTo(AccompanyScope.PARTIAL);
			assertThat(e.sizeLimit()).contains("소형견");
			assertThat(e.conditions()).contains("목줄 착용");
			assertThat(e.extraFee()).contains("5000원");
			assertThat(e.verifiedOn()).isEqualTo(LocalDate.of(2025, 1, 1));
		});
		assertThat(place.allowedPets()).containsExactly(PetType.DOG);
	}

	@Test
	void 넘긴_근거_인스턴스를_나중에_다른_장소에_써도_서로_영향받지_않는다() {
		PetPolicyEvidence given = evidence(PetDataSource.KTO, "126508", PetType.DOG);
		Place place = register(given);
		Place other = register(evidence(PetType.CAT));
		other.applyEvidence(given);

		other.applyEvidence(evidence(PetDataSource.KTO, "126508", PetType.CAT)); // other 의 근거만 바뀌어야 한다

		assertThat(place.petPolicies()).singleElement()
			.satisfies(p -> assertThat(p.allowedPets()).containsExactly(PetType.DOG));
		assertThat(place.allowedPets()).containsExactly(PetType.DOG);
	}

	@Test
	void 근거_조회_결과는_스냅샷이라_이후_변경을_반영하지_않고_고칠_수도_없다() {
		Place place = register(evidence(PetDataSource.KTO, "126508", PetType.DOG));
		PetPolicy before = place.petPolicies().getFirst();

		place.applyEvidence(evidence(PetDataSource.KTO, "126508", PetType.CAT));

		assertThat(before.allowedPets()).containsExactly(PetType.DOG);
		assertThat(place.petPolicies().getFirst().allowedPets()).containsExactly(PetType.CAT);
		assertThatThrownBy(() -> before.allowedPets().add(PetType.CAT))
			.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void 근거를_제거하면_합집합에서_빠진다() {
		Place place = register(evidence(PetType.DOG), evidence(PetDataSource.KTO, "126508", PetType.CAT));

		place.removeEvidence(PetDataSource.KTO, KTO_ID);

		assertThat(place.petPolicies()).hasSize(1);
		assertThat(place.allowedPets()).containsExactly(PetType.DOG);
		assertThat(place.hasEvidence(PetDataSource.KTO, KTO_ID)).isFalse();
	}

	@Test
	void 마지막_근거는_제거할_수_없고_isOnlyEvidence로_삭제_대상임을_알_수_있다() {
		Place place = register(evidence(PetDataSource.KTO, "126508", PetType.DOG));

		assertThat(place.isOnlyEvidence(PetDataSource.KTO, KTO_ID)).isTrue();
		assertThatThrownBy(() -> place.removeEvidence(PetDataSource.KTO, KTO_ID))
			.isInstanceOf(IllegalStateException.class);
		assertThat(place.petPolicies()).hasSize(1);
		assertThat(place.allowedPets()).containsExactly(PetType.DOG);
	}

	@Test
	void 근거가_여럿이면_isOnlyEvidence는_false() {
		Place place = register(evidence(PetDataSource.KTO, "126508", PetType.DOG), evidence(PetType.DOG));

		assertThat(place.isOnlyEvidence(PetDataSource.KTO, KTO_ID)).isFalse();
		assertThat(place.isOnlyEvidence(PetDataSource.KTO, new SourceRecordId("없음"))).isFalse();
	}

	@Test
	void 없는_근거는_제거할_수_없다() {
		Place place = register(evidence(PetType.DOG), evidence(PetType.CAT));

		assertThatThrownBy(() -> place.removeEvidence(PetDataSource.KTO, KTO_ID))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 근거는_verifiedOn_최신순이고_같으면_출처_순이다() {
		LocalDate old = LocalDate.of(2022, 11, 30);
		LocalDate recent = LocalDate.of(2024, 5, 1);
		Place place = register(evidenceOn(PetDataSource.KCISA, "a", old), evidenceOn(PetDataSource.KCISA, "b", recent),
				evidenceOn(PetDataSource.KTO, "c", recent));

		assertThat(place.petPolicies()).extracting(e -> e.sourceRecordId().value()).containsExactly("c", "b", "a");
		assertThatThrownBy(() -> place.petPolicies().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private static PetPolicyEvidence evidenceOn(PetDataSource source, String recordId, LocalDate verifiedOn) {
		return PetPolicyEvidence.of(source, new SourceRecordId(recordId), new HashSet<>(Set.of(PetType.DOG)),
				AccompanyScope.UNKNOWN, null, null, null, verifiedOn);
	}

	@Test
	void 출처별_근거_유무를_안다() {
		Place place = register(evidence(PetDataSource.KTO, KTO_ID.value(), PetType.DOG));

		assertThat(place.hasEvidenceFrom(PetDataSource.KTO)).isTrue();
		assertThat(place.hasEvidenceFrom(PetDataSource.KCISA)).isFalse();
	}

	@Test
	void 주어진_레코드를_빼고도_출처의_근거가_남는지_안다() {
		Place place = register(evidence(PetDataSource.KCISA, "a", PetType.DOG),
				evidence(PetDataSource.KCISA, "b", PetType.DOG), evidence(PetDataSource.KTO, "c", PetType.DOG));

		assertThat(place.hasEvidenceFromExcept(PetDataSource.KCISA, Set.of())).isTrue();
		assertThat(place.hasEvidenceFromExcept(PetDataSource.KCISA, Set.of(new SourceRecordId("a")))).isTrue();
		assertThat(place.hasEvidenceFromExcept(PetDataSource.KCISA,
				Set.of(new SourceRecordId("a"), new SourceRecordId("b"))))
			.isFalse();
		// 다른 출처의 같은 레코드 ID 는 빼지 않는다
		assertThat(place.hasEvidenceFromExcept(PetDataSource.KTO,
				Set.of(new SourceRecordId("a"), new SourceRecordId("b"))))
			.isTrue();
		assertThat(place.hasEvidenceFromExcept(PetDataSource.KTO, Set.of(new SourceRecordId("c")))).isFalse();
	}

	private static final Instant CHECKED_AT = Instant.parse("2026-12-09T03:00:00Z");

	@Test
	void 등록_직후에는_카카오_장소를_확인하지_않은_상태다() {
		Place place = register(evidence(PetType.DOG));

		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
		assertThat(place.kakaoPlaceId()).isEmpty();
		assertThat(place.kakaoCheckedAt()).isEmpty();
	}

	@Test
	void 카카오_장소를_연결하면_ID와_확인_시각을_가진다() {
		Place place = register(evidence(PetType.DOG));

		place.linkKakaoPlace(new KakaoPlaceId("26338954"), CHECKED_AT);

		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
		assertThat(place.kakaoPlaceId()).contains(new KakaoPlaceId("26338954"));
		assertThat(place.kakaoCheckedAt()).contains(CHECKED_AT);
	}

	@Test
	void 카카오_장소를_못_찾으면_ID_없이_확인_시각만_가진다() {
		Place place = register(evidence(PetType.DOG));

		place.markKakaoPlaceNotFound(CHECKED_AT);

		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		assertThat(place.kakaoPlaceId()).isEmpty();
		assertThat(place.kakaoCheckedAt()).contains(CHECKED_AT);
	}

	@Test
	void 연결된_장소를_못_찾음으로_바꾸면_카카오_ID를_지운다() {
		Place place = register(evidence(PetType.DOG));
		place.linkKakaoPlace(new KakaoPlaceId("26338954"), CHECKED_AT);
		Instant later = CHECKED_AT.plusSeconds(60);

		place.markKakaoPlaceNotFound(later);

		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		assertThat(place.kakaoPlaceId()).isEmpty();
		assertThat(place.kakaoCheckedAt()).contains(later);
	}

	@Test
	void 다시_연결하면_새_ID와_확인_시각으로_덮어쓴다() {
		Place place = register(evidence(PetType.DOG));
		place.markKakaoPlaceNotFound(CHECKED_AT);
		place.linkKakaoPlace(new KakaoPlaceId("1"), CHECKED_AT);
		Instant later = CHECKED_AT.plusSeconds(60);

		place.linkKakaoPlace(new KakaoPlaceId("2"), later);

		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
		assertThat(place.kakaoPlaceId()).contains(new KakaoPlaceId("2"));
		assertThat(place.kakaoCheckedAt()).contains(later);
	}

	@Test
	void 카카오_연결_인자가_null이면_상태를_바꾸지_않고_거부한다() {
		Place place = register(evidence(PetType.DOG));

		assertThatThrownBy(() -> place.linkKakaoPlace(null, CHECKED_AT)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> place.linkKakaoPlace(new KakaoPlaceId("1"), null))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> place.markKakaoPlaceNotFound(null)).isInstanceOf(NullPointerException.class);
		assertThat(place.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
		assertThat(place.kakaoPlaceId()).isEmpty();
		assertThat(place.kakaoCheckedAt()).isEmpty();
	}


	@Test
	void retireKeepsEvidenceAndMarksRetired() {
		Place place = register(evidence(PetDataSource.KTO, "1", PetType.DOG));

		place.retire();

		assertThat(place.isRetired()).isTrue();
		assertThat(place.status()).isEqualTo(PlaceStatus.RETIRED);
		assertThat(place.petPolicies()).hasSize(1);
	}

	@Test
	void retireTwiceThrows() {
		Place place = register(evidence(PetType.DOG));
		place.retire();

		assertThatThrownBy(place::retire).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void reviveActiveThrows() {
		Place place = register(evidence(PetType.DOG));

		assertThatThrownBy(() -> place.revive(evidence(PetType.DOG))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void reviveWithSameRecordUpdatesEvidence() {
		Place place = register(evidence(PetDataSource.KTO, "1", PetType.DOG));
		place.retire();
		LocalDate newer = LocalDate.of(2026, 12, 1);

		place.revive(PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId("1"), Set.of(PetType.CAT),
				AccompanyScope.ALL_AREAS, null, null, null, newer));

		assertThat(place.isRetired()).isFalse();
		assertThat(place.petPolicies()).singleElement().satisfies(p -> assertThat(p.verifiedOn()).isEqualTo(newer));
		assertThat(place.allows(PetType.CAT)).isTrue();
		assertThat(place.allows(PetType.DOG)).isFalse();
	}

	@Test
	void reviveWithOtherRecordReplacesLeftover() {
		Place place = register(evidence(PetDataSource.KTO, "old", PetType.DOG));
		place.retire();

		place.revive(evidence(PetDataSource.KTO, "new", PetType.CAT));

		assertThat(place.isRetired()).isFalse();
		assertThat(place.hasEvidence(PetDataSource.KTO, new SourceRecordId("old"))).isFalse();
		assertThat(place.hasEvidence(PetDataSource.KTO, new SourceRecordId("new"))).isTrue();
		assertThat(place.petPolicies()).hasSize(1);
		assertThat(place.allows(PetType.CAT)).isTrue();
		assertThat(place.allows(PetType.DOG)).isFalse();
	}

	@Test
	void reviveFromOtherSourceKeepsLeftoverOfOriginalSource() {
		Place place = register(evidence(PetDataSource.KCISA, "old", PetType.DOG));
		place.retire();

		place.revive(evidence(PetDataSource.KTO, "k", PetType.CAT));

		assertThat(place.isRetired()).isFalse();
		assertThat(place.hasEvidence(PetDataSource.KCISA, new SourceRecordId("old"))).isTrue();
		assertThat(place.hasEvidence(PetDataSource.KTO, new SourceRecordId("k"))).isTrue();
		assertThat(place.petPolicies()).hasSize(2);
	}

	@Test
	void submitCreatesActivePlaceWithUserEvidenceAndSubmitter() {
		Place place = Place.submit(NAME, PlaceCategory.CAFE, SEOUL, evidence(PetDataSource.USER, "u1", PetType.CAT), 7L);

		assertThat(place.isActive()).isTrue();
		assertThat(place.submittedBy()).hasValue(7L);
		assertThat(place.address()).isEmpty();
		assertThat(place.isPetDedicated()).isFalse();
		assertThat(place.allows(PetType.CAT)).isTrue();
		assertThat(place.isUserSubmittedOnly()).isTrue();
	}

	@Test
	void submitRejectsNonUserEvidence() {
		assertThatThrownBy(
				() -> Place.submit(NAME, PlaceCategory.CAFE, SEOUL, evidence(PetDataSource.KTO, "k", PetType.DOG), 7L))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void registeredPlaceHasNoSubmitter() {
		assertThat(register(evidence(PetDataSource.KTO, "k", PetType.DOG)).submittedBy()).isEmpty();
	}

	@Test
	void hideMovesActiveToHidden() {
		Place place = register(evidence(PetDataSource.USER, "u1", PetType.DOG));

		place.hide();

		assertThat(place.isHidden()).isTrue();
		assertThat(place.isActive()).isFalse();
		assertThat(place.status()).isEqualTo(PlaceStatus.HIDDEN);
	}

	@Test
	void hideIsIdempotent() {
		Place place = register(evidence(PetDataSource.USER, "u1", PetType.DOG));
		place.hide();

		place.hide();

		assertThat(place.isHidden()).isTrue();
	}

	@Test
	void hideIgnoresRetired() {
		Place place = register(evidence(PetDataSource.KTO, "k", PetType.DOG));
		place.retire();

		place.hide();

		assertThat(place.isRetired()).isTrue();
	}

	@Test
	void userSubmittedOnlyIsFalseWhenPublicEvidenceExists() {
		Place place = register(evidence(PetDataSource.USER, "u1", PetType.DOG));
		place.applyEvidence(evidence(PetDataSource.KTO, "k", PetType.DOG));

		assertThat(place.isUserSubmittedOnly()).isFalse();
	}

	@Test
	void reviveBySubmissionRecordsSubmitter() {
		Place place = register(evidence(PetDataSource.KTO, "k", PetType.DOG));
		place.retire();

		place.reviveBySubmission(evidence(PetDataSource.USER, "u", PetType.CAT), 9L);

		assertThat(place.isActive()).isTrue();
		assertThat(place.submittedBy()).hasValue(9L);
		assertThat(place.hasEvidence(PetDataSource.USER, new SourceRecordId("u"))).isTrue();
	}

	@Test
	void reviveBySubmissionRejectsNonUserEvidence() {
		Place place = register(evidence(PetDataSource.KTO, "k", PetType.DOG));
		place.retire();

		assertThatThrownBy(() -> place.reviveBySubmission(evidence(PetDataSource.KCISA, "c", PetType.DOG), 9L))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
