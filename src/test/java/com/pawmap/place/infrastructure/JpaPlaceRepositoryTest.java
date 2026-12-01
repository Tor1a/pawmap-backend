package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Set;

import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.SearchRadius;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * DB 없이 어댑터의 조립 로직만 검증한다. (PostGIS 쿼리 자체는 JpaPlaceRepositoryIntegrationTest)
 */
class JpaPlaceRepositoryTest {

	private final PlaceJpaRepository jpaRepository = mock(PlaceJpaRepository.class);

	private final JpaPlaceRepository repository = new JpaPlaceRepository(jpaRepository);

	@Test
	void id_조회와_애그리거트_로딩_사이에_삭제된_장소는_건너뛰고_거리순을_유지한다() {
		given(jpaRepository.findIdsWithin(anyDouble(), anyDouble(), anyDouble())).willReturn(List.of(3L, 1L, 2L));
		// id 1은 두 번째 쿼리 전에 삭제됐다고 가정
		given(jpaRepository.findAllWithAllowedPetsByIdIn(any(Long[].class)))
			.willReturn(List.of(placeWithId(2L), placeWithId(3L)));

		List<Place> result = repository.findNearby(new Location(37.5665, 126.9780), new SearchRadius(3000));

		assertThat(result).extracting(p -> p.id().orElseThrow().value()).containsExactly(3L, 2L);
	}

	private static Place placeWithId(long id) {
		Place place = Place.register(new PlaceName("장소" + id), PlaceCategory.CAFE, null,
				new Location(37.5665, 126.9780), Set.of(PetType.DOG));
		ReflectionTestUtils.setField(place, "id", id);
		return place;
	}

}
