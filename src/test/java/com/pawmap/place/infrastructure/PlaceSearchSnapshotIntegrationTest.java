package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.application.PlaceQueryService;
import com.pawmap.place.application.PlaceResult;
import com.pawmap.place.application.SearchNearbyPlacesQuery;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * 목록·상세 조회의 두 쿼리 사이에 다른 트랜잭션이 변경을 커밋해도 같은 스냅샷을 읽는지 검증한다.
 * <p>
 * 테스트 트랜잭션이 있으면 서비스의 격리 수준이 적용되지 않으므로 {@code @Transactional} 을 붙이지 않고 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceSearchSnapshotIntegrationTest {

	private static final SearchNearbyPlacesQuery CAT_NEARBY = new SearchNearbyPlacesQuery(37.5665, 126.9780, 1000,
			"CAT");

	@Autowired
	PlaceQueryService placeQueryService;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	@Autowired
	AtomicReference<Runnable> betweenQueries;

	/** 허용 반려동물 합집합과 근거의 반려동물을 함께 CAT → DOG 로 바꾼다 (애그리거트가 하는 변경과 같은 결과). */
	private static final String CHANGE_CAT_TO_DOG = """
			WITH union_changed AS (UPDATE place_allowed_pet SET pet_type = 'DOG' WHERE place_id = ? RETURNING place_id)
			UPDATE place_pet_evidence_pet SET pet_type = 'DOG'
			FROM place_pet_evidence e, union_changed
			WHERE e.place_id = union_changed.place_id AND evidence_id = e.id
			""";

	long placeId;

	@BeforeEach
	void setUp() {
		placeId = jdbcTemplate.queryForObject("""
				INSERT INTO place (name, category, latitude, longitude)
				VALUES ('고양이 카페', 'CAFE', 37.5670, 126.9780) RETURNING id
				""", Long.class);
		jdbcTemplate.update("INSERT INTO place_allowed_pet (place_id, pet_type) VALUES (?, 'CAT')", placeId);
		Long evidenceId = jdbcTemplate.queryForObject("""
				INSERT INTO place_pet_evidence (place_id, source, source_record_id, scope, verified_on)
				VALUES (?, 'KCISA', 'snapshot-' || ?, 'ALL_AREAS', DATE '2022-11-30') RETURNING id
				""", Long.class, placeId, placeId);
		jdbcTemplate.update("INSERT INTO place_pet_evidence_pet (evidence_id, pet_type) VALUES (?, 'CAT')", evidenceId);
	}

	@AfterEach
	void tearDown() {
		betweenQueries.set(null);
		jdbcTemplate.update("DELETE FROM place WHERE id = ?", placeId);
	}

	@Test
	void 두_쿼리_사이에_허용_반려동물이_바뀌어도_검색_조건과_응답이_일치한다() {
		commitBetweenQueries(CHANGE_CAT_TO_DOG);

		assertThat(placeQueryService.searchNearby(CAT_NEARBY)).singleElement().satisfies(place -> {
			assertThat(place.allowedPets()).containsExactly("CAT");
			assertThat(place.petPolicies()).singleElement()
				.satisfies(policy -> assertThat(policy.allowedPets()).containsExactly("CAT"));
		});

		assertThat(placeQueryService.searchNearby(CAT_NEARBY)).isEmpty(); // 다음 검색에는 커밋된 변경이 보인다
	}

	@Test
	void 두_쿼리_사이에_위치가_반경_밖으로_바뀌어도_검색_조건과_응답이_일치한다() {
		commitBetweenQueries("UPDATE place SET latitude = 35.0 WHERE id = ?");

		assertThat(placeQueryService.searchNearby(CAT_NEARBY)).singleElement()
			.extracting(PlaceResult::lat)
			.isEqualTo(37.5670);

		assertThat(placeQueryService.searchNearby(CAT_NEARBY)).isEmpty();
	}

	@Test
	void 상세_조회_중에_장소와_허용_반려동물과_근거가_함께_바뀌어도_같은_시점의_값을_반환한다() {
		commitBetweenQueries("""
				WITH renamed AS (UPDATE place SET name = '강아지 카페' WHERE id = ? RETURNING id),
				     union_changed AS (
				         UPDATE place_allowed_pet SET pet_type = 'DOG' FROM renamed WHERE place_id = renamed.id
				     )
				UPDATE place_pet_evidence_pet SET pet_type = 'DOG'
				FROM place_pet_evidence e, renamed
				WHERE e.place_id = renamed.id AND evidence_id = e.id
				""");

		PlaceResult before = placeQueryService.getPlace(placeId);
		assertThat(before.name()).isEqualTo("고양이 카페");
		assertThat(before.allowedPets()).containsExactly("CAT");
		assertThat(before.petPolicies()).singleElement()
			.satisfies(policy -> assertThat(policy.allowedPets()).containsExactly("CAT"));

		PlaceResult after = placeQueryService.getPlace(placeId);
		assertThat(after.name()).isEqualTo("강아지 카페");
		assertThat(after.allowedPets()).containsExactly("DOG");
		assertThat(after.petPolicies()).singleElement()
			.satisfies(policy -> assertThat(policy.allowedPets()).containsExactly("DOG"));
	}

	/** 첫 번째 쿼리 직후, 별도 트랜잭션에서 변경을 한 번 커밋한다. */
	private void commitBetweenQueries(String sql) {
		var newTransaction = new TransactionTemplate(transactionManager);
		newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		betweenQueries
			.set(() -> newTransaction.executeWithoutResult(status -> jdbcTemplate.update(sql, placeId)));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class InterleavingConfiguration {

		@Bean
		AtomicReference<Runnable> betweenQueries() {
			return new AtomicReference<>();
		}

		/** 실제 쿼리를 그대로 실행하되, 두 번째 쿼리 직전에 {@code betweenQueries} 를 실행하는 Repository. */
		@Bean
		@Primary
		PlaceRepository interleavingPlaceRepository(PlaceJpaRepository real, AtomicReference<Runnable> betweenQueries) {
			PlaceJpaRepository interleaving = mock(PlaceJpaRepository.class);
			doAnswer(call -> real.findIdsWithinAllowing(call.getArgument(0), call.getArgument(1), call.getArgument(2),
					call.getArgument(3)))
				.when(interleaving)
				.findIdsWithinAllowing(anyDouble(), anyDouble(), anyDouble(), anyString());
			doAnswer(call -> {
				Runnable change = betweenQueries.getAndSet(null);
				if (change != null) {
					change.run();
				}
				return real.findAllWithPetsAndPoliciesByIdIn(call.getArgument(0));
			}).when(interleaving).findAllWithPetsAndPoliciesByIdIn(any(Long[].class));
			// 상세: 장소 본체를 읽은 직후(허용 반려동물 지연 로딩 전)에 실행한다
			doAnswer(call -> {
				Optional<Place> place = real.findById(call.getArgument(0));
				Runnable change = betweenQueries.getAndSet(null);
				if (change != null) {
					change.run();
				}
				return place;
			}).when(interleaving).findById(anyLong());
			return new JpaPlaceRepository(interleaving);
		}

	}

}
