package com.pawmap.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ReviewChecksTest {

	@Test
	void 반려동물이_비면_예외() {
		assertThatThrownBy(() -> new ReviewChecks(Set.of(), Set.of(), VisitedArea.INDOOR, true))
			.isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void 강아지인데_크기가_없으면_예외() {
		assertThatThrownBy(() -> new ReviewChecks(Set.of(PetType.DOG), Set.of(), VisitedArea.INDOOR, true))
			.isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void 고양이만인데_크기가_있으면_예외() {
		assertThatThrownBy(
				() -> new ReviewChecks(Set.of(PetType.CAT), Set.of(PetSize.SMALL), VisitedArea.INDOOR, true))
			.isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void 강아지와_고양이_소형이면_통과() {
		ReviewChecks checks = new ReviewChecks(EnumSet.of(PetType.DOG, PetType.CAT), EnumSet.of(PetSize.SMALL),
				VisitedArea.PARTIAL, false);
		assertThat(checks.pets()).containsExactlyInAnyOrder(PetType.DOG, PetType.CAT);
		assertThat(checks.sizes()).containsExactly(PetSize.SMALL);
	}

	@Test
	void 방문_구역이_null이면_예외() {
		assertThatThrownBy(() -> new ReviewChecks(Set.of(PetType.CAT), Set.of(), null, true))
			.isInstanceOf(InvalidReviewException.class);
	}

	@Test
	void 집합은_불변_복사본() {
		Set<PetType> pets = EnumSet.of(PetType.CAT);
		ReviewChecks checks = new ReviewChecks(pets, Set.of(), VisitedArea.INDOOR, true);
		pets.add(PetType.DOG);
		assertThat(checks.pets()).containsExactly(PetType.CAT);
		assertThatThrownBy(() -> checks.pets().add(PetType.DOG)).isInstanceOf(UnsupportedOperationException.class);
	}

}
