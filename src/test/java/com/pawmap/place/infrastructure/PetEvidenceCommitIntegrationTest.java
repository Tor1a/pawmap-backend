package com.pawmap.place.infrastructure;

import java.util.ArrayList;
import java.util.List;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.Place;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceFixtures;
import com.pawmap.place.domain.PlaceId;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.PlaceRepository;
import com.pawmap.place.domain.SourceRecordId;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * (source, source_record_id) 유니크 제약은 커밋 시점에 검사한다(DEFERRABLE INITIALLY DEFERRED). 롤백되는 테스트로는
 * 커밋 시점 검사를 확인할 수 없으므로 {@code @Transactional} 을 붙이지 않고 실제로 커밋한 뒤 직접 정리한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PetEvidenceCommitIntegrationTest {

	private static final Location CENTER = new Location(37.5665, 126.9780);

	private static final SourceRecordId AGAIN = new SourceRecordId("commit-again");

	@Autowired
	PlaceRepository placeRepository;

	@Autowired
	EntityManager entityManager;

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	PlatformTransactionManager transactionManager;

	private final List<Long> createdPlaceIds = new ArrayList<>();

	@AfterEach
	void tearDown() {
		createdPlaceIds.forEach(id -> jdbcTemplate.update("DELETE FROM place WHERE id = ?", id));
	}

	@Test
	void 근거를_제거한_뒤_같은_출처_레코드를_다시_반영하면_한_번의_flush로_커밋된다() {
		PlaceId id = saveWithTwoEvidences();

		inTransaction(() -> {
			Place place = placeRepository.findById(id).orElseThrow();
			place.removeEvidence(PetDataSource.KTO, AGAIN);
			place.applyEvidence(PlaceFixtures.evidence(PetDataSource.KTO, AGAIN.value(), PetType.CAT));
		});

		assertReapplied(id);
	}

	@Test
	void 근거를_제거하고_flush한_뒤_같은_출처_레코드를_다시_반영해도_커밋된다() {
		PlaceId id = saveWithTwoEvidences();

		inTransaction(() -> {
			Place place = placeRepository.findById(id).orElseThrow();
			place.removeEvidence(PetDataSource.KTO, AGAIN);
			entityManager.flush(); // 제거한 근거의 DELETE 가 먼저 실행된 상태 (쿼리 전 자동 flush 와 같다)
			place.applyEvidence(PlaceFixtures.evidence(PetDataSource.KTO, AGAIN.value(), PetType.CAT));
		});

		assertReapplied(id);
	}

	@Test
	void 같은_출처_레코드를_두_장소의_근거로_커밋하면_거절된다() {
		assertThatThrownBy(() -> inTransaction(() -> {
			placeRepository.save(placeWith(PlaceFixtures.evidence(PetDataSource.KTO, "commit-dup", PetType.DOG)));
			placeRepository.save(placeWith(PlaceFixtures.evidence(PetDataSource.KTO, "commit-dup", PetType.CAT)));
		})).rootCause().hasMessageContaining("uq_place_pet_evidence_source_record");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM place_pet_evidence WHERE source_record_id = 'commit-dup'", Integer.class))
			.isZero();
	}

	private PlaceId saveWithTwoEvidences() {
		var created = new ArrayList<PlaceId>();
		inTransaction(() -> created.add(placeRepository
			.save(placeWith(PlaceFixtures.evidence(PetType.DOG),
					PlaceFixtures.evidence(PetDataSource.KTO, AGAIN.value(), PetType.DOG)))
			.id()
			.orElseThrow()));
		createdPlaceIds.add(created.getFirst().value());
		return created.getFirst();
	}

	private void assertReapplied(PlaceId id) {
		inTransaction(() -> {
			Place found = placeRepository.findById(id).orElseThrow();
			assertThat(found.petPolicies()).hasSize(2);
			assertThat(found.petPolicies()).filteredOn(p -> p.sourceRecordId().equals(AGAIN))
				.singleElement()
				.satisfies(p -> assertThat(p.allowedPets()).containsExactly(PetType.CAT));
			assertThat(found.allowedPets()).containsExactly(PetType.DOG, PetType.CAT);
		});
	}

	private static Place placeWith(PetPolicyEvidence... evidences) {
		return Place.register(new PlaceName("커밋 테스트"), PlaceCategory.CAFE, null, CENTER, false,
				List.of(evidences));
	}

	private void inTransaction(Runnable work) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
	}

}
