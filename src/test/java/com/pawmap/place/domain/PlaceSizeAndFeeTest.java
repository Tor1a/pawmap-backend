package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 근거가 여럿일 때 장소 단위 크기·요금 값과 그 값을 정한 근거.
 */
class PlaceSizeAndFeeTest {

	private static PetPolicyEvidence ev(String recordId, LocalDate verifiedOn, String sizeLimit, String conditions,
			String extraFee) {
		return PetPolicyEvidence.of(PetDataSource.KCISA, new SourceRecordId(recordId), Set.of(PetType.DOG),
				AccompanyScope.ALL_AREAS, sizeLimit, conditions, extraFee, verifiedOn);
	}

	private static Place place(PetPolicyEvidence... evidences) {
		return Place.register(new PlaceName("장소"), PlaceCategory.ACCOMMODATION, null, new Location(33.46, 126.31),
				false, List.of(evidences));
	}

	private static final LocalDate NEW = LocalDate.of(2024, 5, 1);

	private static final LocalDate MID = LocalDate.of(2023, 5, 1);

	private static final LocalDate OLD = LocalDate.of(2022, 5, 1);

	@Test
	void 근거_하나면_그_근거의_값이다() {
		Place place = place(ev("a", NEW, "5kg 이하", null, "10,000원"));

		assertThat(place.sizeAllowance()).isEqualTo(SizeAllowance.UP_TO_SMALL);
		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.CHARGED);
		assertThat(place.sizeAllowanceBasis()).contains(place.petPolicies().get(0));
		assertThat(place.extraFeeStatusBasis()).contains(place.petPolicies().get(0));
	}

	@Test
	void 크기는_가장_좁은_값이고_확인_안_됨_근거는_비교에서_뺀다() {
		Place place = place(ev("a", NEW, null, null, null), ev("b", MID, "모두 가능", null, null),
				ev("c", OLD, "소형/대형", null, null));

		assertThat(place.sizeAllowance()).isEqualTo(SizeAllowance.CONDITIONAL);
		assertThat(place.sizeAllowanceBasis().orElseThrow().sourceRecordId().value()).isEqualTo("c");
	}

	@Test
	void 크기_순서는_소형까지_중형까지_조건_있음_대형_가능이다() {
		assertThat(place(ev("a", NEW, "모두 가능", null, null), ev("b", OLD, "15kg 이하", null, null)).sizeAllowance())
			.isEqualTo(SizeAllowance.UP_TO_MEDIUM);
		assertThat(place(ev("a", NEW, "소형/중형", null, null), ev("b", OLD, "소형", null, null)).sizeAllowance())
			.isEqualTo(SizeAllowance.UP_TO_SMALL);
		assertThat(place(ev("a", NEW, "소형/대형", null, null), ev("b", OLD, "15kg 이하", null, null)).sizeAllowance())
			.isEqualTo(SizeAllowance.UP_TO_MEDIUM);
	}

	@Test
	void 근거가_모두_확인_안_됨이면_확인_안_됨이고_정한_근거가_없다() {
		Place place = place(ev("a", NEW, null, null, null), ev("b", OLD, null, null, null));

		assertThat(place.sizeAllowance()).isEqualTo(SizeAllowance.UNKNOWN);
		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.UNKNOWN);
		assertThat(place.sizeAllowanceBasis()).isEmpty();
		assertThat(place.extraFeeStatusBasis()).isEmpty();
	}

	@Test
	void 같은_값을_낸_근거가_여럿이면_petPolicies_순서로_첫_근거_하나가_정한다() {
		Place place = place(ev("old", OLD, "5kg 이하", null, "없음"), ev("new", NEW, "소형", null, "없음"));

		assertThat(place.sizeAllowance()).isEqualTo(SizeAllowance.UP_TO_SMALL);
		assertThat(place.sizeAllowanceBasis().orElseThrow().sourceRecordId().value()).isEqualTo("new");
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("new");
	}

	@Test
	void 요금은_하나라도_있음이면_있음이다() {
		Place place = place(ev("a", NEW, null, null, "없음"), ev("b", OLD, null, null, "변동"));

		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.CHARGED);
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("b");
	}

	@Test
	void 요금은_확인_안_됨을_뺀_나머지가_모두_없음이면_없음이다() {
		Place place = place(ev("a", NEW, null, null, null), ev("b", OLD, null, null, "없음"));

		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.NONE);
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("b");
	}

	@Test
	void 요금_없음이어도_조건의_예치금으로_있음이_되면_그_근거가_정한다() {
		Place place = place(ev("a", NEW, null, null, "없음"), ev("b", OLD, null, "환경예치금 50,000원", "없음"));

		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.CHARGED);
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("b");
	}

	@Test
	void 크기와_요금은_서로_다른_근거가_정할_수_있다() {
		Place place = place(ev("a", NEW, "모두 가능", null, "10,000원"), ev("b", OLD, "10kg 이하", null, "없음"));

		assertThat(place.sizeAllowanceBasis().orElseThrow().sourceRecordId().value()).isEqualTo("b");
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("a");
	}

	@Test
	void 근거별_분류값을_낸다() {
		PetPolicy policy = place(ev("a", NEW, "모두 가능", "대형견 입장 불가", "없음")).petPolicies().get(0);

		assertThat(policy.sizeAllowance()).isEqualTo(SizeAllowance.UP_TO_MEDIUM);
		assertThat(policy.extraFeeStatus()).isEqualTo(ExtraFeeStatus.NONE);
	}

	@Test
	void 요금_원문이_없는_근거의_조건에_입장료가_있으면_그_근거가_있음을_정한다() {
		// 2281 PTP 애견테마파크 모양: KTO(요금 원문 없음, 조건에 입장료) + KCISA(요금 "없음")
		Place place = place(ev("kto", NEW, null, "자유이용,목줄 착용 / 강아지 입장료 5,000원", null),
				ev("kcisa", OLD, "모두 가능", "제한사항 없음", "없음"));

		assertThat(place.extraFeeStatus()).isEqualTo(ExtraFeeStatus.CHARGED);
		assertThat(place.extraFeeStatusBasis().orElseThrow().sourceRecordId().value()).isEqualTo("kto");
	}

}
