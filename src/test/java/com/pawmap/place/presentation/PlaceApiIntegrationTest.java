package com.pawmap.place.presentation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SourceRecordId;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * openapi.yaml 의 GET /api/places, GET /api/places/{id} 동작 검증. 각 테스트는 롤백된다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class PlaceApiIntegrationTest {

	@Autowired
	MockMvc mockMvc;

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	EntityManager entityManager;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Test
	void 목록은_반경_안_장소를_거리순으로_명세_형식대로_반환한다() throws Exception {
		Place near = save("가까운 카페", new Address("서울 중구 세종대로 110"), 37.5670, 126.9780, PetType.CAT,
				PetType.DOG);
		save("조금 먼 공원", null, 37.5665 + 0.018, 126.9780, PetType.DOG);
		save("먼 공원", null, 37.5665 + 0.045, 126.9780, PetType.DOG);

		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[*].name", contains("가까운 카페", "조금 먼 공원")))
			.andExpect(jsonPath("$[0].id").value(near.id().orElseThrow().value()))
			.andExpect(jsonPath("$[0].category").value("CAFE"))
			.andExpect(jsonPath("$[0].address").value("서울 중구 세종대로 110"))
			.andExpect(jsonPath("$[0].lat").value(37.5670))
			.andExpect(jsonPath("$[0].lng").value(126.9780))
			.andExpect(jsonPath("$[0].allowedPets", contains("DOG", "CAT")))
			// 명세상 address 는 선택이지만 null 불가 → 주소 없는 장소는 키 자체가 없어야 한다
			.andExpect(jsonPath("$[1]", not(hasKey("address"))));
	}

	@Test
	void 목록은_radius와_petType으로_거른다() throws Exception {
		save("강아지 카페", null, 37.5670, 126.9780, PetType.DOG);
		save("고양이 카페", null, 37.5675, 126.9780, PetType.CAT);
		save("2km 고양이", null, 37.5665 + 0.018, 126.9780, PetType.CAT);

		mockMvc
			.perform(get("/api/places").param("lat", "37.5665")
				.param("lng", "126.9780")
				.param("radius", "1000")
				.param("petType", "CAT"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].name", contains("고양이 카페")));
	}

	@Test
	void placesArePublic() throws Exception {
		Place place = save("공개 카페", null, 37.5670, 126.9780, PetType.DOG);

		// 보안 설정이 들어와도 장소 조회는 토큰 없이 된다 (만료·위조 토큰을 보내도 무시)
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk());
		mockMvc.perform(get("/api/places/{id}", place.id().orElseThrow().value()))
			.andExpect(status().isOk());
		mockMvc
			.perform(get("/api/places").param("lat", "37.5665")
				.param("lng", "126.9780")
				.header("Authorization", "Bearer expired-or-forged"))
			.andExpect(status().isOk());
		mockMvc.perform(head("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk());
	}

	@Test
	void 결과가_없으면_빈_배열() throws Exception {
		mockMvc.perform(get("/api/places").param("lat", "0").param("lng", "0"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void 잘못된_입력은_400() throws Exception {
		mockMvc.perform(get("/api/places").param("lng", "126.9780"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400));
		mockMvc.perform(get("/api/places").param("lat", "91").param("lng", "126.9780"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "-181"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("radius", "0"))
			.andExpect(status().isBadRequest());
		// 명세의 radius maximum(2147483647)을 넘는 값
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("radius", "2147483648"))
			.andExpect(status().isBadRequest());
		// 빈 radius 는 생략과 다르다 → 기본값이 아니라 400
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("radius", ""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		// 빈 petType 은 '필터 없음'이 아니라 정의되지 않은 값 → 400
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("petType", ""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("petType", " "))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/places").param("lat", "37.5").param("lng", "126.9").param("petType", "BIRD"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		mockMvc.perform(get("/api/places/abc")).andExpect(status().isBadRequest());
	}

	@Test
	void 상세는_장소를_반환한다() throws Exception {
		Place place = save("주소 없는 공원", null, 37.5670, 126.9780, PetType.DOG);
		long id = place.id().orElseThrow().value();

		mockMvc.perform(get("/api/places/{id}", id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.name").value("주소 없는 공원"))
			.andExpect(jsonPath("$", not(hasKey("address")))) // doesNotExist()는 null 값에도 통과하므로 키 부재를 직접 검사
			.andExpect(jsonPath("$.allowedPets", contains("DOG")));
	}

	@Test
	void 은퇴한_장소는_상세_404이고_반경_검색에_없다() throws Exception {
		Place place = PlaceFixtures.place("은퇴한 공원", null, new Location(37.5670, 126.9780), PetType.DOG);
		place.retire();
		long id = saveAndClear(place).id().orElseThrow().value();

		mockMvc.perform(get("/api/places/{id}", id)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].name", not(org.hamcrest.Matchers.hasItem("은퇴한 공원"))));
	}

	@Test
	void 카카오_장소와_연결된_장소는_kakaoPlaceId를_반환한다() throws Exception {
		Place place = PlaceFixtures.place("브릭야드", null, new Location(37.5281, 127.4373), PetType.DOG);
		place.linkKakaoPlace(new KakaoPlaceId("1843265871"), Instant.parse("2026-12-09T00:00:00Z"));
		long id = saveAndClear(place).id().orElseThrow().value();

		mockMvc.perform(get("/api/places/{id}", id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kakaoPlaceId").value("1843265871"));
		mockMvc.perform(get("/api/places").param("lat", "37.5281").param("lng", "127.4373"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].kakaoPlaceId").value("1843265871"));
	}

	@Test
	void 카카오_장소를_못_찾았거나_확인_전이면_kakaoPlaceId_키가_없다() throws Exception {
		long unchecked = save("확인 전 공원", null, 37.5670, 126.9780, PetType.DOG).id().orElseThrow().value();
		Place notFound = PlaceFixtures.place("못 찾은 공원", null, new Location(37.5671, 126.9781), PetType.DOG);
		notFound.markKakaoPlaceNotFound(Instant.parse("2026-12-09T00:00:00Z"));
		long notFoundId = saveAndClear(notFound).id().orElseThrow().value();

		mockMvc.perform(get("/api/places/{id}", unchecked))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", not(hasKey("kakaoPlaceId"))));
		mockMvc.perform(get("/api/places/{id}", notFoundId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", not(hasKey("kakaoPlaceId"))));
	}

	@Test
	void 없는_id는_404_ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/places/{id}", Long.MAX_VALUE))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(404));
		mockMvc.perform(get("/api/places/{id}", 0)).andExpect(status().isNotFound());
	}

	@Test
	void DB에_근거와_허용_반려동물이_없는_장소가_있어도_목록과_상세를_조회한다() throws Exception {
		// 도메인으로는 등록할 수 없지만 SQL 로 직접 넣으면 생길 수 있는 데이터
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO place (name, category, latitude, longitude)
				VALUES ('반려동물 정보 없음', 'CAFE', 37.5670, 126.9780) RETURNING id
				""", Long.class);

		mockMvc.perform(get("/api/places/{id}", id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.allowedPets", empty()))
			.andExpect(jsonPath("$.petDedicated").value(false))
			.andExpect(jsonPath("$.sizeAllowance").value("UNKNOWN"))
			.andExpect(jsonPath("$.extraFeeStatus").value("UNKNOWN"))
			.andExpect(jsonPath("$.petPolicies", empty()));
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].allowedPets", empty()));
		mockMvc
			.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780").param("petType", "DOG"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void 목록과_상세는_출처별_동반_근거를_최신순으로_반환하고_없는_원문은_키를_생략한다() throws Exception {
		PetPolicyEvidence kcisa = PetPolicyEvidence.of(PetDataSource.KCISA, new SourceRecordId("문화정보원 레코드"),
				Set.of(PetType.DOG, PetType.CAT), AccompanyScope.PARTIAL, "15kg 이하", "야외만 반려동물 동반 가능",
				"1마리당 5,000원", LocalDate.of(2022, 11, 30));
		PetPolicyEvidence kto = PetPolicyEvidence.of(PetDataSource.KTO, new SourceRecordId("126508"),
				Set.of(PetType.DOG), AccompanyScope.ALL_AREAS, null, null, null, LocalDate.of(2024, 5, 1));
		Place place = placeRepository.save(Place.register(new PlaceName("멍멍 카페"), PlaceCategory.CULTURE, null,
				new Location(37.5670, 126.9780), true, List.of(kcisa, kto)));
		entityManager.flush();
		entityManager.clear();
		long id = place.id().orElseThrow().value();

		for (String path : List.of("$[0]", "$")) {
			var request = path.equals("$") ? get("/api/places/{id}", id)
					: get("/api/places").param("lat", "37.5665").param("lng", "126.9780");
			mockMvc.perform(request)
				.andExpect(status().isOk())
				.andExpect(jsonPath(path + ".category").value("CULTURE"))
				.andExpect(jsonPath(path + ".petDedicated").value(true))
				.andExpect(jsonPath(path + ".allowedPets", contains("DOG", "CAT")))
				.andExpect(jsonPath(path + ".petPolicies", hasSize(2)))
				.andExpect(jsonPath(path + ".petPolicies[0].source").value("KTO"))
				.andExpect(jsonPath(path + ".petPolicies[0].sourceName").value("한국관광공사"))
				.andExpect(jsonPath(path + ".petPolicies[0].scope").value("ALL_AREAS"))
				.andExpect(jsonPath(path + ".petPolicies[0].allowedPets", contains("DOG")))
				.andExpect(jsonPath(path + ".petPolicies[0].verifiedOn").value("2024-05-01"))
				.andExpect(jsonPath(path + ".petPolicies[0]", not(hasKey("sizeLimit"))))
				.andExpect(jsonPath(path + ".petPolicies[0]", not(hasKey("conditions"))))
				.andExpect(jsonPath(path + ".petPolicies[0]", not(hasKey("extraFee"))))
				.andExpect(jsonPath(path + ".petPolicies[1].source").value("KCISA"))
				.andExpect(jsonPath(path + ".petPolicies[1].sourceName").value("한국문화정보원"))
				.andExpect(jsonPath(path + ".petPolicies[1].scope").value("PARTIAL"))
				.andExpect(jsonPath(path + ".petPolicies[1].allowedPets", contains("DOG", "CAT")))
				.andExpect(jsonPath(path + ".petPolicies[1].sizeLimit").value("15kg 이하"))
				.andExpect(jsonPath(path + ".petPolicies[1].conditions").value("야외만 반려동물 동반 가능"))
				.andExpect(jsonPath(path + ".petPolicies[1].extraFee").value("1마리당 5,000원"))
				.andExpect(jsonPath(path + ".petPolicies[1].verifiedOn").value("2022-11-30"))
				// 크기·요금은 원문이 있는 KCISA 근거가 정하고, 원문이 없는 KTO 근거는 비교에서 빠진다
				.andExpect(jsonPath(path + ".sizeAllowance").value("UP_TO_MEDIUM"))
				.andExpect(jsonPath(path + ".extraFeeStatus").value("CHARGED"))
				.andExpect(jsonPath(path + ".petPolicies[0].decidesSize").value(false))
				.andExpect(jsonPath(path + ".petPolicies[0].decidesExtraFee").value(false))
				.andExpect(jsonPath(path + ".petPolicies[1].decidesSize").value(true))
				.andExpect(jsonPath(path + ".petPolicies[1].decidesExtraFee").value(true));
		}
	}

	@Test
	void 식약처_근거는_출처_표시_이름을_식품의약품안전처로_반환한다() throws Exception {
		PetPolicyEvidence mfds = PetPolicyEvidence.of(PetDataSource.MFDS, new SourceRecordId("멍카페|서울 마포구 백범로 1"),
				Set.of(PetType.DOG, PetType.CAT), AccompanyScope.UNKNOWN, null, null, null, LocalDate.of(2026, 12, 1));
		Place place = placeRepository.save(Place.register(new PlaceName("멍카페"), PlaceCategory.CAFE, null,
				new Location(37.5670, 126.9780), false, List.of(mfds)));
		entityManager.flush();
		entityManager.clear();

		mockMvc.perform(get("/api/places/{id}", place.id().orElseThrow().value()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.petPolicies[0].source").value("MFDS"))
			.andExpect(jsonPath("$.petPolicies[0].sourceName").value("식품의약품안전처"));
	}

	@Test
	void 회원_제보_장소는_userSubmitted가_true이고_출처_표시_이름은_사용자_제보() throws Exception {
		Place submitted = saveAndClear(Place.submit(new PlaceName("제보 카페"), PlaceCategory.CAFE,
				new Location(37.5670, 126.9780), PlaceFixtures.evidence(PetDataSource.USER, "u-1", PetType.DOG), 7L));
		Place publicPlace = save("공공 공원", null, 37.5671, 126.9780, PetType.DOG);

		mockMvc.perform(get("/api/places/{id}", submitted.id().orElseThrow().value()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.userSubmitted").value(true))
			.andExpect(jsonPath("$.petPolicies[0].source").value("USER"))
			.andExpect(jsonPath("$.petPolicies[0].sourceName").value("사용자 제보"));
		mockMvc.perform(get("/api/places/{id}", publicPlace.id().orElseThrow().value()))
			.andExpect(jsonPath("$.userSubmitted").value(false));
	}

	@Test
	void 숨긴_장소는_상세_404이고_반경_검색에_없다() throws Exception {
		Place place = Place.submit(new PlaceName("숨긴 카페"), PlaceCategory.CAFE, new Location(37.5670, 126.9780),
				PlaceFixtures.evidence(PetDataSource.USER, "u-2", PetType.DOG), 7L);
		place.hide();
		long id = saveAndClear(place).id().orElseThrow().value();

		mockMvc.perform(get("/api/places/{id}", id)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].name", not(org.hamcrest.Matchers.hasItem("숨긴 카페"))));
	}

	@Test
	void 반려동물_전용이_아닌_장소는_petDedicated가_false() throws Exception {
		Place place = save("공원", null, 37.5670, 126.9780, PetType.DOG);

		mockMvc.perform(get("/api/places/{id}", place.id().orElseThrow().value()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.petDedicated").value(false))
			.andExpect(jsonPath("$.petPolicies", hasSize(1)));
	}

	@Test
	void 목록과_상세의_reviewSummary는_장소별_리뷰_수를_반환한다() throws Exception {
		Place two = save("리뷰 둘 카페", null, 37.5670, 126.9780, PetType.DOG);
		Place one = save("리뷰 하나 카페", null, 37.5672, 126.9780, PetType.DOG);
		Place none = save("리뷰 없는 카페", null, 37.5674, 126.9780, PetType.DOG);
		long m1 = member("a");
		long m2 = member("b");
		review(two, m1, true);
		review(two, m2, false);
		review(one, m1, true);

		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.name=='리뷰 둘 카페')].reviewSummary.reviewCount").value(2))
			.andExpect(jsonPath("$[?(@.name=='리뷰 둘 카페')].reviewSummary.revisitCount").value(1))
			.andExpect(jsonPath("$[?(@.name=='리뷰 하나 카페')].reviewSummary.reviewCount").value(1))
			.andExpect(jsonPath("$[?(@.name=='리뷰 없는 카페')].reviewSummary.reviewCount").value(0));

		mockMvc.perform(get("/api/places/{id}", two.id().orElseThrow().value()))
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(2))
			.andExpect(jsonPath("$.reviewSummary.pets.DOG").value(2))
			.andExpect(jsonPath("$.reviewSummary.sizes.SMALL").value(2));
		mockMvc.perform(get("/api/places/{id}", none.id().orElseThrow().value()))
			.andExpect(jsonPath("$.reviewSummary.reviewCount").value(0))
			.andExpect(jsonPath("$.reviewSummary.visitedAreas.PARTIAL").value(0));
	}

	private long member(String nickname) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO member (provider, provider_user_id, nickname, role, status, joined_at)
				VALUES ('KAKAO', ?, ?, 'USER', 'ACTIVE', now()) RETURNING id
				""", Long.class, "place-api-" + nickname, nickname);
	}

	private void review(Place place, long memberId, boolean revisit) {
		jdbcTemplate.update("""
				INSERT INTO review (place_id, member_id, with_dog, with_cat, size_small, size_medium, size_large,
				                    visited_area, revisit, created_at, updated_at)
				VALUES (?, ?, true, false, true, false, false, 'INDOOR', ?, now(), now())
				""", place.id().orElseThrow().value(), memberId, revisit);
	}

	private Place save(String name, Address address, double lat, double lng, PetType... pets) {
		return saveAndClear(PlaceFixtures.place(name, address, new Location(lat, lng), pets));
	}

	private Place saveAndClear(Place unsaved) {
		Place place = placeRepository.save(unsaved);
		entityManager.flush();
		entityManager.clear();
		return place;
	}

}
