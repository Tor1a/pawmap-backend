package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PetPolicyEvidenceTest {

	private static final SourceRecordId ID = new SourceRecordId("126508");

	private static final LocalDate DAY = LocalDate.of(2022, 11, 30);

	@Test
	void 허용_반려동물이_비어_있으면_만들_수_없다() {
		assertThatThrownBy(() -> of(Set.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> of(null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 허용_반려동물에_null이_있으면_만들_수_없다() {
		Set<PetType> withNull = new HashSet<>();
		withNull.add(PetType.DOG);
		withNull.add(null);

		assertThatThrownBy(() -> of(withNull)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 필수값이_없으면_만들_수_없다() {
		Set<PetType> dog = Set.of(PetType.DOG);
		assertThatThrownBy(() -> PetPolicyEvidence.of(null, ID, dog, AccompanyScope.UNKNOWN, null, null, null, DAY))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> PetPolicyEvidence.of(PetDataSource.KTO, null, dog, AccompanyScope.UNKNOWN, null,
				null, null, DAY))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> PetPolicyEvidence.of(PetDataSource.KTO, ID, dog, null, null, null, null, DAY))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> PetPolicyEvidence.of(PetDataSource.KTO, ID, dog, AccompanyScope.UNKNOWN, null, null,
				null, null))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	void 원문은_앞뒤_공백을_지우고_비어_있으면_없는_값이다() {
		PetPolicyEvidence evidence = PetPolicyEvidence.of(PetDataSource.KCISA, ID, Set.of(PetType.DOG),
				AccompanyScope.ALL_AREAS, " 15kg 이하 ", " ", null, DAY);

		assertThat(evidence.sizeLimit()).contains("15kg 이하");
		assertThat(evidence.conditions()).isEmpty();
		assertThat(evidence.extraFee()).isEmpty();
	}

	@Test
	void 허용_반려동물은_정렬된_읽기_전용_집합이고_원본_변경에_영향받지_않는다() {
		Set<PetType> pets = new HashSet<>(Set.of(PetType.CAT, PetType.DOG));
		PetPolicyEvidence evidence = of(pets);
		pets.clear();

		assertThat(evidence.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		assertThatThrownBy(() -> evidence.allowedPets().add(PetType.DOG))
			.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void 다른_출처_레코드의_근거로는_바꿀_수_없다() {
		PetPolicyEvidence evidence = of(Set.of(PetType.DOG));
		PetPolicyEvidence other = PetPolicyEvidence.of(PetDataSource.KCISA, ID, Set.of(PetType.DOG),
				AccompanyScope.UNKNOWN, null, null, null, DAY);

		assertThatThrownBy(() -> evidence.updateFrom(other)).isInstanceOf(IllegalArgumentException.class);
	}

	private static PetPolicyEvidence of(Set<PetType> pets) {
		return PetPolicyEvidence.of(PetDataSource.KTO, ID, pets, AccompanyScope.UNKNOWN, null, null, null, DAY);
	}

}
