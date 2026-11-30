package com.pawmap.place.presentation;

import java.util.Set;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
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
	void 없는_id는_404_ProblemDetail() throws Exception {
		mockMvc.perform(get("/api/places/{id}", Long.MAX_VALUE))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(404));
		mockMvc.perform(get("/api/places/{id}", 0)).andExpect(status().isNotFound());
	}

	@Test
	void DB에_허용_반려동물이_없는_장소가_있어도_목록과_상세를_조회한다() throws Exception {
		// 도메인으로는 등록할 수 없지만 SQL 로 직접 넣으면 생길 수 있는 데이터
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO place (name, category, latitude, longitude)
				VALUES ('반려동물 정보 없음', 'CAFE', 37.5670, 126.9780) RETURNING id
				""", Long.class);

		mockMvc.perform(get("/api/places/{id}", id))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.allowedPets", empty()));
		mockMvc.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].allowedPets", empty()));
		mockMvc
			.perform(get("/api/places").param("lat", "37.5665").param("lng", "126.9780").param("petType", "DOG"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(0)));
	}

	private Place save(String name, Address address, double lat, double lng, PetType... pets) {
		Place place = placeRepository.save(Place.register(new PlaceName(name), PlaceCategory.CAFE, address,
				new Location(lat, lng), Set.of(pets)));
		entityManager.flush();
		entityManager.clear();
		return place;
	}

}
