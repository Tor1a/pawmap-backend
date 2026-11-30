package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Set;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PostGIS(geography + ST_DWithin) 반경 검색 검증. 각 테스트는 롤백된다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class JpaPlaceRepositoryIntegrationTest {

	/** 서울시청 */
	private static final Location CENTER = new Location(37.5665, 126.9780);

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	EntityManager entityManager;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Test
	void 반경_안의_장소만_가까운_순으로_조회한다() {
		Place far = save("5km 북쪽", 37.5665 + 0.045, 126.9780, PetType.DOG);
		Place twoKm = save("2km 북쪽", 37.5665 + 0.018, 126.9780, PetType.DOG);
		Place near = save("500m 북쪽", 37.5665 + 0.0045, 126.9780, PetType.CAT);
		flushAndClear();

		List<Place> result = placeRepository.findNearby(CENTER, new SearchRadius(3000));

		assertThat(names(result)).containsExactly("500m 북쪽", "2km 북쪽");
		assertThat(result).noneMatch(p -> p.id().equals(far.id()));
		assertThat(near.id()).isPresent();
		assertThat(twoKm.id()).isPresent();
	}

	@Test
	void 반경을_줄이면_범위_밖_장소는_빠진다() {
		save("500m 북쪽", 37.5665 + 0.0045, 126.9780, PetType.DOG);
		save("2km 북쪽", 37.5665 + 0.018, 126.9780, PetType.DOG);
		flushAndClear();

		assertThat(names(placeRepository.findNearby(CENTER, new SearchRadius(1000)))).containsExactly("500m 북쪽");
		assertThat(placeRepository.findNearby(CENTER, new SearchRadius(100))).isEmpty();
	}

	@Test
	void 반경은_미터_단위_구면거리로_계산한다() {
		// 위도 0.0045도 ≈ 500.4m (geography 기준)
		save("약 500m", 37.5665 + 0.0045, 126.9780, PetType.DOG);
		flushAndClear();

		assertThat(placeRepository.findNearby(CENTER, new SearchRadius(495))).isEmpty();
		assertThat(placeRepository.findNearby(CENTER, new SearchRadius(510))).hasSize(1);
	}

	@Test
	void 반려동물_조건이_있으면_허용하는_장소만_조회한다() {
		save("강아지만", 37.5665 + 0.001, 126.9780, PetType.DOG);
		save("고양이만", 37.5665 + 0.002, 126.9780, PetType.CAT);
		save("둘다", 37.5665 + 0.003, 126.9780, PetType.DOG, PetType.CAT);
		flushAndClear();

		assertThat(names(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(3000), PetType.CAT)))
			.containsExactly("고양이만", "둘다");
		assertThat(names(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(3000), PetType.DOG)))
			.containsExactly("강아지만", "둘다");
	}

	@Test
	void 조회한_장소는_허용_반려동물을_모두_가진다() {
		save("둘다", 37.5665 + 0.003, 126.9780, PetType.DOG, PetType.CAT);
		flushAndClear();

		List<Place> result = placeRepository.findNearbyAllowing(CENTER, new SearchRadius(3000), PetType.CAT);

		assertThat(result).singleElement()
			.satisfies(p -> assertThat(p.allowedPets()).containsExactly(PetType.DOG, PetType.CAT));
	}

	@Test
	void 거리가_같으면_id_오름차순() {
		Place first = save("같은 위치 A", 37.5670, 126.9780, PetType.DOG);
		Place second = save("같은 위치 B", 37.5670, 126.9780, PetType.DOG);
		flushAndClear();

		List<Place> result = placeRepository.findNearby(CENTER, new SearchRadius(3000));

		assertThat(result).extracting(Place::id).containsExactly(first.id(), second.id());
	}

	@Test
	void id로_조회하고_없으면_빈_값() {
		Place saved = save("카페", 37.5670, 126.9780, PetType.DOG);
		flushAndClear();
		PlaceId id = saved.id().orElseThrow();

		Place found = placeRepository.findById(id).orElseThrow();
		assertThat(found.name()).isEqualTo(new PlaceName("카페"));
		assertThat(found.location()).isEqualTo(new Location(37.5670, 126.9780));
		assertThat(found.allows(PetType.DOG)).isTrue();

		assertThat(placeRepository.findById(new PlaceId(id.value() + 1000))).isEmpty();
	}

	@Test
	void 결과가_JDBC_파라미터_한도_65535개를_넘어도_조회한다() {
		int count = 65_536;
		jdbcTemplate.update("""
				WITH inserted AS (
				    INSERT INTO place (name, category, latitude, longitude)
				    SELECT '대량', 'CAFE', 10, 10 FROM generate_series(1, ?)
				    RETURNING id
				)
				INSERT INTO place_allowed_pet (place_id, pet_type) SELECT id, 'DOG' FROM inserted
				""", count);

		List<Place> result = placeRepository.findNearby(new Location(10, 10), new SearchRadius(1000));

		assertThat(result).hasSize(count);
		assertThat(result.getLast().allowedPets()).containsExactly(PetType.DOG);
	}

	private Place save(String name, double lat, double lng, PetType... pets) {
		return placeRepository.save(Place.register(new PlaceName(name), PlaceCategory.CAFE, null,
				new Location(lat, lng), Set.of(pets)));
	}

	private void flushAndClear() {
		entityManager.flush();
		entityManager.clear();
	}

	private static List<String> names(List<Place> places) {
		return places.stream().map(p -> p.name().value()).toList();
	}

}
