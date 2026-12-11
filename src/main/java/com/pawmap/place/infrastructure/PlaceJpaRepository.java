package com.pawmap.place.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.Place;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PlaceJpaRepository extends JpaRepository<Place, Long> {

	/**
	 * 반경 안 장소 id를 가까운 순(같으면 id 오름차순)으로 조회한다. place.location 은 geography(Point, 4326).
	 */
	@Query(value = """
			SELECT p.id
			FROM place p
			WHERE ST_DWithin(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography), :radius)
			  AND p.status = 'ACTIVE'
			ORDER BY ST_Distance(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography)), p.id
			""", nativeQuery = true)
	List<Long> findIdsWithin(@Param("lat") double lat, @Param("lng") double lng, @Param("radius") double radiusMeters);

	/**
	 * {@link #findIdsWithin}과 같되 은퇴한 장소도 포함한다. 숨긴 장소는 되살아나면 안 되므로 뺀다.
	 */
	@Query(value = """
			SELECT p.id
			FROM place p
			WHERE ST_DWithin(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography), :radius)
			  AND p.status <> 'HIDDEN'
			ORDER BY ST_Distance(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography)), p.id
			""", nativeQuery = true)
	List<Long> findIdsWithinIncludingRetired(@Param("lat") double lat, @Param("lng") double lng,
			@Param("radius") double radiusMeters);

	@Query(value = """
			SELECT p.id
			FROM place p
			WHERE ST_DWithin(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography), :radius)
			  AND p.status = 'ACTIVE'
			  AND EXISTS (SELECT 1 FROM place_allowed_pet ap WHERE ap.place_id = p.id AND ap.pet_type = :petType)
			ORDER BY ST_Distance(p.location, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography)), p.id
			""", nativeQuery = true)
	List<Long> findIdsWithinAllowing(@Param("lat") double lat, @Param("lng") double lng,
			@Param("radius") double radiusMeters, @Param("petType") String petType);

	/**
	 * 장소를 허용 반려동물·동반 근거(근거별 반려동물 포함)와 함께 한 쿼리로 읽는다.
	 * <p>
	 * id 목록을 배열 파라미터 하나로 넘긴다. {@code IN :ids} 는 id 마다 파라미터를 만들어 JDBC 한도(65,535개)를 넘을 수 있다.
	 * 세 컬렉션 모두 Set 이라 조인으로 늘어난 행이 중복 원소가 되지 않는다.
	 */
	@Query("""
			SELECT DISTINCT p
			FROM Place p
			LEFT JOIN FETCH p.allowedPets
			LEFT JOIN FETCH p.evidences e
			LEFT JOIN FETCH e.allowedPets
			WHERE cast(sql('(? = ANY(?))', p.id, :ids) as Boolean) = true
			""")
	List<Place> findAllWithPetsAndPoliciesByIdIn(@Param("ids") Long[] ids);

	@Query("SELECT p FROM Place p JOIN p.evidences e WHERE e.source = :source AND e.sourceRecordId.value = :id")
	Optional<Place> findBySourceRecord(@Param("source") PetDataSource source, @Param("id") String sourceRecordId);

	@Query(value = """
			SELECT e.source_record_id
			FROM place_pet_evidence e
			JOIN place p ON p.id = e.place_id AND p.status = 'ACTIVE'
			WHERE e.source = :source
			""", nativeQuery = true)
	Set<String> findSourceRecordIds(@Param("source") String source);

	@Query(value = """
			SELECT e.source_record_id, e.verified_on
			FROM place_pet_evidence e
			JOIN place p ON p.id = e.place_id AND p.status = 'ACTIVE'
			WHERE e.source = :source
			""", nativeQuery = true)
	List<Object[]> findVerifiedOnRows(@Param("source") String source);

	@Query("SELECT p.id FROM Place p WHERE p.kakaoLinkStatus = :status AND p.status = com.pawmap.place.domain.PlaceStatus.ACTIVE ORDER BY p.id")
	List<Long> findIdsByKakaoLinkStatus(@Param("status") KakaoLinkStatus status);

	/**
	 * PostgreSQL 트랜잭션 수준 advisory lock. 커밋·롤백 때 풀린다. pg_advisory_xact_lock 은 void 를 돌려주므로 1 로 감싼다.
	 */
	@Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:classId, :objectId)) AS l", nativeQuery = true)
	int advisoryXactLock(@Param("classId") int classId, @Param("objectId") int objectId);

}
