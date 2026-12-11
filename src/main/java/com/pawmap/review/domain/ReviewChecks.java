package com.pawmap.review.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 리뷰의 체크 항목. 함께 간 반려동물, 강아지 크기, 방문 구역, 재방문 의사.
 * <p>
 * 불변식: 반려동물은 1종 이상, 강아지가 있으면 크기가 1개 이상, 강아지가 없으면 크기는 없다.
 */
public record ReviewChecks(Set<PetType> pets, Set<PetSize> sizes, VisitedArea visitedArea, boolean revisit) {

	public ReviewChecks {
		if (pets == null || pets.isEmpty()) {
			throw new InvalidReviewException("반려동물은 1종 이상이어야 합니다");
		}
		if (visitedArea == null) {
			throw new InvalidReviewException("방문 구역은 필수입니다");
		}
		Set<PetSize> sizeSet = sizes == null || sizes.isEmpty() ? EnumSet.noneOf(PetSize.class)
				: EnumSet.copyOf(sizes);
		boolean dog = pets.contains(PetType.DOG);
		if (dog && sizeSet.isEmpty()) {
			throw new InvalidReviewException("강아지와 함께 갔다면 크기를 1개 이상 골라야 합니다");
		}
		if (!dog && !sizeSet.isEmpty()) {
			throw new InvalidReviewException("강아지가 없으면 크기를 고를 수 없습니다");
		}
		pets = Collections.unmodifiableSet(EnumSet.copyOf(pets));
		sizes = Collections.unmodifiableSet(sizeSet);
	}

}
