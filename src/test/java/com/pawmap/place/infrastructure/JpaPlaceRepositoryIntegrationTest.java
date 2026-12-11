package com.pawmap.place.infrastructure;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicy;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SearchRadius;
import com.pawmap.place.domain.SourceRecordId;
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

	@Test
	void 근거와_반려동물_전용_여부를_저장하고_다시_읽는다() {
		PetPolicyEvidence kto = PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId("126508"),
				Set.of(PetType.DOG), AccompanyScope.PARTIAL, "소형견", "목줄 착용", null, LocalDate.of(2024, 5, 1));
		PetPolicyEvidence kcisa = PetPolicyEvidence.of(PetDataSource.KCISA, new SourceRecordId("멍멍카페|서울 중구"),
				Set.of(PetType.DOG, PetType.CAT), AccompanyScope.ALL_AREAS, null, null, "1마리당 5000원",
				LocalDate.of(2022, 11, 30));
		Place saved = placeRepository.save(Place.register(new PlaceName("멍멍 카페"), PlaceCategory.CAFE, null, CENTER,
				true, List.of(kcisa, kto)));
		flushAndClear();

		Place found = placeRepository.findById(saved.id().orElseThrow()).orElseThrow();

		assertThat(found.isPetDedicated()).isTrue();
		assertThat(found.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		assertThat(found.petPolicies()).hasSize(2);
		PetPolicy first = found.petPolicies().getFirst();
		assertThat(first.source()).isEqualTo(PetDataSource.KTO);
		assertThat(first.sourceRecordId()).isEqualTo(new SourceRecordId("126508"));
		assertThat(first.scope()).isEqualTo(AccompanyScope.PARTIAL);
		assertThat(first.allowedPets()).containsExactly(PetType.DOG);
		assertThat(first.sizeLimit()).contains("소형견");
		assertThat(first.conditions()).contains("목줄 착용");
		assertThat(first.extraFee()).isEmpty();
		assertThat(first.verifiedOn()).isEqualTo(LocalDate.of(2024, 5, 1));
		assertThat(found.petPolicies().get(1).extraFee()).contains("1마리당 5000원");
		assertThat(found.petPolicies().get(1).allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
	}

	@Test
	void 목록_조회도_근거를_함께_읽는다() {
		Place place = placeRepository.save(Place.register(new PlaceName("둘다"), PlaceCategory.CAFE, null, CENTER,
				false, List.of(PlaceFixtures.evidence(PetType.DOG), PlaceFixtures.evidence(PetType.DOG, PetType.CAT))));
		flushAndClear();

		List<Place> result = placeRepository.findNearby(CENTER, new SearchRadius(100));

		assertThat(result).singleElement().satisfies(p -> {
			assertThat(p.id()).isEqualTo(place.id());
			assertThat(p.petPolicies()).hasSize(2); // 조인으로 늘어난 행이 근거를 중복시키지 않는다
			assertThat(p.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		});
	}

	@Test
	void 같은_출처_레코드의_근거를_교체하면_행을_고치고_합집합을_다시_저장한다() {
		PetPolicyEvidence dogOnly = PlaceFixtures.evidence(PetDataSource.KCISA, "같은 레코드", PetType.DOG);
		Place saved = placeRepository.save(Place.register(new PlaceName("카페"), PlaceCategory.CAFE, null, CENTER,
				false, List.of(dogOnly)));
		flushAndClear();

		Place place = placeRepository.findById(saved.id().orElseThrow()).orElseThrow();
		place.applyEvidence(PlaceFixtures.evidence(PetDataSource.KCISA, "같은 레코드", PetType.CAT));
		flushAndClear(); // 지우고 새로 넣으면 (source, source_record_id) 유니크 제약에 걸린다

		assertThat(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(100), PetType.CAT)).hasSize(1);
		assertThat(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(100), PetType.DOG)).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence WHERE place_id = ?",
				Integer.class, saved.id().orElseThrow().value()))
			.isEqualTo(1);
	}

	@Test
	void 근거를_제거하면_행과_합집합에서_빠진다() {
		PetPolicyEvidence cat = PlaceFixtures.evidence(PetDataSource.KTO, "cat", PetType.CAT);
		Place saved = placeRepository.save(Place.register(new PlaceName("카페"), PlaceCategory.CAFE, null, CENTER,
				false, List.of(PlaceFixtures.evidence(PetType.DOG), cat)));
		flushAndClear();

		Place place = placeRepository.findById(saved.id().orElseThrow()).orElseThrow();
		place.removeEvidence(PetDataSource.KTO, new SourceRecordId("cat"));
		flushAndClear();

		Place found = placeRepository.findById(saved.id().orElseThrow()).orElseThrow();
		assertThat(found.petPolicies()).hasSize(1);
		assertThat(found.allowedPets()).containsExactly(PetType.DOG);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence WHERE source_record_id = 'cat'",
				Integer.class))
			.isZero();
	}

	@Test
	void 장소를_삭제하면_근거도_함께_지워진다() {
		Place saved = save("카페", 37.5670, 126.9780, PetType.DOG, PetType.CAT);
		flushAndClear();

		placeRepository.delete(placeRepository.findById(saved.id().orElseThrow()).orElseThrow());
		flushAndClear();

		assertThat(placeRepository.findById(saved.id().orElseThrow())).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence", Integer.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence_pet", Integer.class)).isZero();
	}

	@Test
	void 출처_레코드로_장소를_찾는다() {
		Place saved = placeRepository.save(Place.register(new PlaceName("카페"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(PlaceFixtures.evidence(PetDataSource.KCISA, "찾는 레코드", PetType.DOG))));
		flushAndClear();

		Place found = placeRepository.findBySourceRecord(PetDataSource.KCISA, new SourceRecordId("찾는 레코드"))
			.orElseThrow();

		assertThat(found.id()).isEqualTo(saved.id());
		assertThat(placeRepository.findBySourceRecord(PetDataSource.KTO, new SourceRecordId("찾는 레코드"))).isEmpty();
		assertThat(placeRepository.findBySourceRecord(PetDataSource.KCISA, new SourceRecordId("다른 레코드")))
			.isEmpty();
	}

	@Test
	void 출처의_원본_레코드_ID와_확인일을_읽는다() {
		LocalDate other = LocalDate.of(2026, 3, 16);
		placeRepository.save(Place.register(new PlaceName("A"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(PlaceFixtures.evidence(PetDataSource.KCISA, "k1", PetType.DOG),
						PlaceFixtures.evidence(PetDataSource.KTO, "t1", PetType.DOG))));
		placeRepository.save(Place.register(new PlaceName("B"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId("t2"), Set.of(PetType.DOG),
						AccompanyScope.ALL_AREAS, null, null, null, other))));
		flushAndClear();

		assertThat(placeRepository.findVerifiedOnBySourceRecordId(PetDataSource.KTO))
			.containsOnly(Map.entry("t1", PlaceFixtures.VERIFIED_ON), Map.entry("t2", other));
		assertThat(placeRepository.findVerifiedOnBySourceRecordId(PetDataSource.KCISA))
			.containsOnly(Map.entry("k1", PlaceFixtures.VERIFIED_ON));
	}

	@Test
	void 출처의_원본_레코드_ID를_모두_읽는다() {
		placeRepository.save(Place.register(new PlaceName("A"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(PlaceFixtures.evidence(PetDataSource.KCISA, "k1", PetType.DOG),
						PlaceFixtures.evidence(PetDataSource.KTO, "t1", PetType.DOG))));
		placeRepository.save(Place.register(new PlaceName("B"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(PlaceFixtures.evidence(PetDataSource.KCISA, "k2", PetType.DOG))));
		flushAndClear();

		assertThat(placeRepository.findSourceRecordIds(PetDataSource.KCISA)).containsExactlyInAnyOrder("k1", "k2");
		assertThat(placeRepository.findSourceRecordIds(PetDataSource.KTO)).containsExactly("t1");
	}

	@Test
	void 장소_수를_센다() {
		long before = placeRepository.count();
		save("A", 37.5670, 126.9780, PetType.DOG);
		save("B", 37.5671, 126.9780, PetType.DOG);
		flushAndClear();

		assertThat(placeRepository.count()).isEqualTo(before + 2);
	}

	@Test
	void 카카오_장소_연결_상태를_저장하고_다시_읽는다() {
		Instant checkedAt = Instant.parse("2026-12-09T03:00:00Z");
		Place linked = save("브릭야드", 37.5665, 126.9780, PetType.DOG);
		Place notFound = save("냥냥카페", 37.5665, 126.9780, PetType.CAT);
		Place unchecked = save("멍멍카페", 37.5665, 126.9780, PetType.DOG);
		linked.linkKakaoPlace(new KakaoPlaceId("26338954"), checkedAt);
		notFound.markKakaoPlaceNotFound(checkedAt);
		flushAndClear();

		Place loadedLinked = placeRepository.findById(linked.id().orElseThrow()).orElseThrow();
		assertThat(loadedLinked.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.LINKED);
		assertThat(loadedLinked.kakaoPlaceId()).contains(new KakaoPlaceId("26338954"));
		assertThat(loadedLinked.kakaoCheckedAt()).contains(checkedAt);
		Place loadedNotFound = placeRepository.findById(notFound.id().orElseThrow()).orElseThrow();
		assertThat(loadedNotFound.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.NOT_FOUND);
		assertThat(loadedNotFound.kakaoPlaceId()).isEmpty();
		assertThat(loadedNotFound.kakaoCheckedAt()).contains(checkedAt);
		Place loadedUnchecked = placeRepository.findById(unchecked.id().orElseThrow()).orElseThrow();
		assertThat(loadedUnchecked.kakaoLinkStatus()).isEqualTo(KakaoLinkStatus.UNCHECKED);
		assertThat(loadedUnchecked.kakaoPlaceId()).isEmpty();
		assertThat(loadedUnchecked.kakaoCheckedAt()).isEmpty();
	}

	@Test
	void 연결된_장소를_못_찾음으로_바꾸면_저장된_카카오_ID가_지워진다() {
		Instant checkedAt = Instant.parse("2026-12-09T03:00:00Z");
		Place place = save("브릭야드", 37.5665, 126.9780, PetType.DOG);
		place.linkKakaoPlace(new KakaoPlaceId("26338954"), checkedAt);
		flushAndClear();
		Place loaded = placeRepository.findById(place.id().orElseThrow()).orElseThrow();
		loaded.markKakaoPlaceNotFound(checkedAt.plusSeconds(60));
		flushAndClear();

		assertThat(jdbcTemplate.queryForMap("SELECT kakao_link_status, kakao_place_id FROM place WHERE id = ?",
				place.id().orElseThrow().value()))
			.containsEntry("kakao_link_status", "NOT_FOUND")
			.containsEntry("kakao_place_id", null);
	}

	@Test
	void 카카오_연결_상태별_장소_id를_id_순으로_조회한다() {
		Instant checkedAt = Instant.parse("2026-12-09T03:00:00Z");
		Place first = save("가", 37.5665, 126.9780, PetType.DOG);
		Place linked = save("나", 37.5665, 126.9780, PetType.DOG);
		Place second = save("다", 37.5665, 126.9780, PetType.DOG);
		Place notFound = save("라", 37.5665, 126.9780, PetType.DOG);
		Place third = save("마", 37.5665, 126.9780, PetType.DOG);
		linked.linkKakaoPlace(new KakaoPlaceId("1"), checkedAt);
		notFound.markKakaoPlaceNotFound(checkedAt);
		flushAndClear();

		// 다른 테스트가 커밋한 장소가 있을 수 있으므로 이 테스트가 만든 장소만 본다
		Set<PlaceId> mine = Set.of(first.id().orElseThrow(), linked.id().orElseThrow(), second.id().orElseThrow(),
				notFound.id().orElseThrow(), third.id().orElseThrow());
		List<PlaceId> unchecked = placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.UNCHECKED);
		assertThat(unchecked).extracting(PlaceId::value).isSorted();
		assertThat(unchecked).filteredOn(mine::contains)
			.containsExactly(first.id().orElseThrow(), second.id().orElseThrow(), third.id().orElseThrow());
		assertThat(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.LINKED)).filteredOn(mine::contains)
			.containsExactly(linked.id().orElseThrow());
		assertThat(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.NOT_FOUND)).filteredOn(mine::contains)
			.containsExactly(notFound.id().orElseThrow());
	}

	@Test
	void 은퇴한_장소는_조회에서_빠지고_은퇴_포함_조회와_출처_레코드_조회에는_있다() {
		Place active = placeRepository.save(Place.register(new PlaceName("활성"), PlaceCategory.CAFE, null, CENTER,
				false, List.of(PlaceFixtures.evidence(PetDataSource.KTO, "act", PetType.DOG))));
		Place retired = placeRepository.save(Place.register(new PlaceName("은퇴"), PlaceCategory.CAFE, null, CENTER,
				false, List.of(PlaceFixtures.evidence(PetDataSource.KTO, "ret", PetType.DOG))));
		retired.retire();
		flushAndClear();

		assertThat(names(placeRepository.findNearby(CENTER, new SearchRadius(1000)))).contains("활성")
			.doesNotContain("은퇴");
		assertThat(names(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(1000), PetType.DOG)))
			.contains("활성")
			.doesNotContain("은퇴");
		assertThat(names(placeRepository.findNearbyIncludingRetired(CENTER, new SearchRadius(1000))))
			.contains("활성", "은퇴");
		assertThat(placeRepository.findSourceRecordIds(PetDataSource.KTO)).contains("act").doesNotContain("ret");
		assertThat(placeRepository.findVerifiedOnBySourceRecordId(PetDataSource.KTO)).containsKey("act")
			.doesNotContainKey("ret");
		assertThat(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.UNCHECKED))
			.contains(active.id().orElseThrow())
			.doesNotContain(retired.id().orElseThrow());
		assertThat(placeRepository.findBySourceRecord(PetDataSource.KTO, new SourceRecordId("ret"))).isPresent();
		assertThat(placeRepository.findById(retired.id().orElseThrow())).isPresent();
	}

	@Test
	void hiddenPlaceExcludedFromSearchDetailAndImportCandidates() {
		Place hidden = placeRepository.save(Place.submit(new PlaceName("숨김"), PlaceCategory.CAFE, CENTER,
				PlaceFixtures.evidence(PetDataSource.USER, "u-hidden", PetType.DOG), 7L));
		hidden.hide();
		flushAndClear();

		assertThat(names(placeRepository.findNearby(CENTER, new SearchRadius(1000)))).doesNotContain("숨김");
		assertThat(names(placeRepository.findNearbyAllowing(CENTER, new SearchRadius(1000), PetType.DOG)))
			.doesNotContain("숨김");
		assertThat(names(placeRepository.findNearbyIncludingRetired(CENTER, new SearchRadius(1000))))
			.doesNotContain("숨김");
		assertThat(placeRepository.findIdsByKakaoLinkStatus(KakaoLinkStatus.UNCHECKED))
			.doesNotContain(hidden.id().orElseThrow());
		Place reloaded = placeRepository.findById(hidden.id().orElseThrow()).orElseThrow();
		assertThat(reloaded.isHidden()).isTrue();
		assertThat(reloaded.submittedBy()).hasValue(7L);
	}

	private Place save(String name, double lat, double lng, PetType... pets) {
		return placeRepository.save(PlaceFixtures.place(name, null, new Location(lat, lng), pets));
	}

	private void flushAndClear() {
		entityManager.flush();
		entityManager.clear();
	}

	private static List<String> names(List<Place> places) {
		return places.stream().map(p -> p.name().value()).toList();
	}

}
