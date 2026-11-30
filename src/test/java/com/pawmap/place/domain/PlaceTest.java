package com.pawmap.place.domain;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaceTest {

	private static final PlaceName NAME = new PlaceName("멍멍 카페");

	private static final Location SEOUL = new Location(37.5665, 126.9780);

	@Test
	void 허용한_반려동물만_allows가_true() {
		Place place = Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, Set.of(PetType.DOG));

		assertThat(place.allows(PetType.DOG)).isTrue();
		assertThat(place.allows(PetType.CAT)).isFalse();
	}

	@Test
	void 허용_반려동물이_비어_있으면_등록할_수_없다() {
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, Set.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 허용_반려동물에_null이_있으면_등록할_수_없다() {
		Set<PetType> withNull = new HashSet<>();
		withNull.add(PetType.DOG);
		withNull.add(null);

		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, withNull))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 필수값이_없으면_등록할_수_없다() {
		Set<PetType> dog = Set.of(PetType.DOG);
		assertThatThrownBy(() -> Place.register(null, PlaceCategory.CAFE, null, SEOUL, dog))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Place.register(NAME, null, null, SEOUL, dog)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Place.register(NAME, PlaceCategory.CAFE, null, null, dog))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	void 주소는_선택이다() {
		Place withoutAddress = Place.register(NAME, PlaceCategory.PARK, null, SEOUL, Set.of(PetType.DOG));
		Place withAddress = Place.register(NAME, PlaceCategory.PARK, new Address("서울 중구 세종대로 110"), SEOUL,
				Set.of(PetType.DOG));

		assertThat(withoutAddress.address()).isEmpty();
		assertThat(withAddress.address()).contains(new Address("서울 중구 세종대로 110"));
	}

	@Test
	void 등록_직후에는_id가_없다() {
		Place place = Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, Set.of(PetType.DOG));

		assertThat(place.id()).isEmpty();
	}

	@Test
	void 허용_반려동물은_정렬된_읽기_전용_집합이고_원본_변경에_영향받지_않는다() {
		Set<PetType> pets = new HashSet<>(Set.of(PetType.CAT, PetType.DOG));
		Place place = Place.register(NAME, PlaceCategory.CAFE, null, SEOUL, pets);
		pets.clear();

		assertThat(place.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		assertThatThrownBy(() -> place.allowedPets().add(PetType.DOG))
			.isInstanceOf(UnsupportedOperationException.class);
		assertThat(place.allowedPets()).isEqualTo(EnumSet.allOf(PetType.class));
	}

}
