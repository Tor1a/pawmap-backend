package com.pawmap.place.infrastructure;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.KakaoLinkStatus;
import com.pawmap.place.domain.KakaoPlaceId;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PlaceCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DB 의 CHECK 제약이 도메인 규칙(enum, PlaceId, PlaceName, Address, SourceRecordId, KakaoPlaceId, 카카오 연결 상태)과 일치하는지 검증한다. enum 에 값을 추가하고
 * 마이그레이션을 빠뜨리면 실패한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class PlaceSchemaIntegrationTest {

	@Autowired
	JdbcTemplate jdbcTemplate;

	@ParameterizedTest
	@EnumSource
	void 모든_PlaceCategory를_저장할_수_있다(PlaceCategory category) {
		assertThat(insertPlace(category.name())).isPositive();
	}

	@ParameterizedTest
	@EnumSource
	void 모든_PetType을_저장할_수_있다(PetType petType) {
		assertThat(insertPet(insertPlace("CAFE"), petType.name())).isEqualTo(1);
	}

	@Test
	void 정의되지_않은_category는_저장할_수_없다() {
		assertThatThrownBy(() -> insertPlace("MUSEUM")).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_category");
	}

	@Test
	void 정의되지_않은_pet_type은_저장할_수_없다() {
		Long placeId = insertPlace("CAFE");

		assertThatThrownBy(() -> insertPet(placeId, "BIRD")).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_allowed_pet_pet_type");
	}

	@ParameterizedTest
	@ValueSource(longs = { 0, -1 })
	void 양수가_아닌_id는_저장할_수_없다(long id) {
		assertThatThrownBy(() -> jdbcTemplate.update("""
				INSERT INTO place (id, name, category, latitude, longitude) VALUES (?, '장소', 'CAFE', 37.5, 127.0)
				""", id)).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_id_positive");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "\t\n", "\u3000" })
	void 비어_있거나_공백뿐인_name은_저장할_수_없다(String name) {
		assertThatThrownBy(() -> insertPlace(name, null)).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_name_not_blank");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "\t\n", "\u3000" })
	void 비어_있거나_공백뿐인_address는_저장할_수_없다(String address) {
		assertThatThrownBy(() -> insertPlace("장소", address)).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_address_not_blank");
	}

	@Test
	void address는_NULL이거나_내용이_있으면_저장할_수_있다() {
		assertThat(insertPlace("장소", null)).isEqualTo(1);
		assertThat(insertPlace("장소", "서울 중구 세종대로 110")).isEqualTo(1);
	}

	@Test
	void pet_dedicated는_생략하면_false() {
		Long placeId = insertPlace("CAFE");

		assertThat(jdbcTemplate.queryForObject("SELECT pet_dedicated FROM place WHERE id = ?", Boolean.class, placeId))
			.isFalse();
	}

	@ParameterizedTest
	@EnumSource
	void 모든_PetDataSource를_저장할_수_있다(PetDataSource source) {
		assertThat(insertEvidence(insertPlace("CAFE"), source.name(), "r1", "UNKNOWN")).isPositive();
	}

	@ParameterizedTest
	@EnumSource
	void 모든_AccompanyScope를_저장할_수_있다(AccompanyScope scope) {
		assertThat(insertEvidence(insertPlace("CAFE"), "KTO", "r1", scope.name())).isPositive();
	}

	@ParameterizedTest
	@EnumSource
	void 근거에_모든_PetType을_저장할_수_있다(PetType petType) {
		Long evidenceId = insertEvidence(insertPlace("CAFE"), "KTO", "r1", "UNKNOWN");

		assertThat(insertEvidencePet(evidenceId, petType.name())).isEqualTo(1);
	}

	@Test
	void 정의되지_않은_source는_저장할_수_없다() {
		Long placeId = insertPlace("CAFE");

		assertThatThrownBy(() -> insertEvidence(placeId, "SEOUL", "r1", "UNKNOWN"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_pet_evidence_source");
	}

	@Test
	void 정의되지_않은_scope는_저장할_수_없다() {
		Long placeId = insertPlace("CAFE");

		assertThatThrownBy(() -> insertEvidence(placeId, "KTO", "r1", "OUTDOOR"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_pet_evidence_scope");
	}

	@Test
	void 근거의_정의되지_않은_pet_type은_저장할_수_없다() {
		Long evidenceId = insertEvidence(insertPlace("CAFE"), "KTO", "r1", "UNKNOWN");

		assertThatThrownBy(() -> insertEvidencePet(evidenceId, "BIRD"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_pet_evidence_pet_pet_type");
	}

	@Test
	void 같은_출처_레코드는_다른_장소에도_한_번만_저장할_수_있다() {
		insertEvidence(insertPlace("CAFE"), "KTO", "126508", "UNKNOWN");
		Long otherPlace = insertPlace("CAFE");
		assertThat(insertEvidence(otherPlace, "KCISA", "126508", "UNKNOWN")).isPositive(); // 출처가 다르면 된다

		// 제약은 커밋 시점에 검사하므로(DEFERRABLE INITIALLY DEFERRED) 롤백되는 이 테스트에서는 즉시 검사로 바꾼다.
		// 커밋 시점 검사 자체는 PetEvidenceCommitIntegrationTest 가 검증한다.
		// 실패한 문장 뒤에는 트랜잭션이 중단되므로 실패 검증을 마지막에 둔다
		jdbcTemplate.execute("SET CONSTRAINTS uq_place_pet_evidence_source_record IMMEDIATE");
		assertThatThrownBy(() -> insertEvidence(otherPlace, "KTO", "126508", "UNKNOWN"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_place_pet_evidence_source_record");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "\t\n", "\u3000" })
	void 비어_있거나_공백뿐인_source_record_id는_저장할_수_없다(String recordId) {
		Long placeId = insertPlace("CAFE");

		assertThatThrownBy(() -> insertEvidence(placeId, "KTO", recordId, "UNKNOWN"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_pet_evidence_source_record_id_not_blank");
	}

	@ParameterizedTest
	@ValueSource(strings = { "size_limit", "conditions", "extra_fee" })
	void 근거_원문은_NULL이거나_내용이_있어야_한다(String column) {
		Long placeId = insertPlace("CAFE");
		String sql = "INSERT INTO place_pet_evidence (place_id, source, source_record_id, scope, verified_on, " + column
				+ ") VALUES (?, 'KTO', ?, 'UNKNOWN', DATE '2022-11-30', ?)";

		assertThat(jdbcTemplate.update(sql, placeId, "null", null)).isEqualTo(1);
		assertThat(jdbcTemplate.update(sql, placeId, "text", "소형견")).isEqualTo(1);
		assertThatThrownBy(() -> jdbcTemplate.update(sql, placeId, "blank", " "))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_pet_evidence_" + column + "_not_blank");
	}

	@Test
	void 장소를_지우면_근거와_근거별_반려동물이_함께_지워진다() {
		Long placeId = insertPlace("CAFE");
		insertEvidencePet(insertEvidence(placeId, "KTO", "r1", "UNKNOWN"), "DOG");

		jdbcTemplate.update("DELETE FROM place WHERE id = ?", placeId);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence", Integer.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM place_pet_evidence_pet", Integer.class)).isZero();
	}

	@Test
	void kakao_link_status는_생략하면_UNCHECKED이고_ID와_확인_시각이_없다() {
		Long placeId = insertPlace("CAFE");

		var row = jdbcTemplate.queryForMap(
				"SELECT kakao_link_status, kakao_place_id, kakao_checked_at FROM place WHERE id = ?", placeId);
		assertThat(row.get("kakao_link_status")).isEqualTo(KakaoLinkStatus.UNCHECKED.name());
		assertThat(row.get("kakao_place_id")).isNull();
		assertThat(row.get("kakao_checked_at")).isNull();
	}

	@ParameterizedTest
	@EnumSource
	void 모든_KakaoLinkStatus를_올바른_조합으로_저장할_수_있다(KakaoLinkStatus status) {
		String kakaoPlaceId = status == KakaoLinkStatus.LINKED ? "26338954" : null;
		boolean checked = status != KakaoLinkStatus.UNCHECKED;

		assertThat(insertKakaoLink(status.name(), kakaoPlaceId, checked)).isEqualTo(1);
	}

	@Test
	void 정의되지_않은_kakao_link_status는_저장할_수_없다() {
		assertThatThrownBy(() -> insertKakaoLink("PENDING", null, true))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_kakao_link_status");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', nullValues = "NULL",
			value = { "LINKED|NULL|true", "NOT_FOUND|26338954|true", "UNCHECKED|26338954|false" })
	void 카카오_장소_ID는_LINKED일_때만_있어야_한다(String status, String kakaoPlaceId, boolean checked) {
		assertThatThrownBy(() -> insertKakaoLink(status, kakaoPlaceId, checked))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_kakao_place_id_linked");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', nullValues = "NULL",
			value = { "UNCHECKED|NULL|true", "LINKED|26338954|false", "NOT_FOUND|NULL|false" })
	void 확인_시각은_UNCHECKED가_아닐_때만_있어야_한다(String status, String kakaoPlaceId, boolean checked) {
		assertThatThrownBy(() -> insertKakaoLink(status, kakaoPlaceId, checked))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_kakao_checked_at");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " ", "12a34", "-1" })
	void 숫자가_아닌_kakao_place_id는_저장할_수_없다(String kakaoPlaceId) {
		assertThatThrownBy(() -> insertKakaoLink("LINKED", kakaoPlaceId, true))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_place_kakao_place_id_digits");
	}

	@Test
	void kakao_place_id는_최대_길이까지_저장할_수_있다() {
		assertThat(insertKakaoLink("LINKED", "1".repeat(KakaoPlaceId.MAX_LENGTH), true)).isEqualTo(1);
		assertThatThrownBy(() -> insertKakaoLink("LINKED", "1".repeat(KakaoPlaceId.MAX_LENGTH + 1), true))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private int insertKakaoLink(String status, String kakaoPlaceId, boolean checked) {
		return jdbcTemplate.update("""
				INSERT INTO place (name, category, latitude, longitude, kakao_link_status, kakao_place_id, kakao_checked_at)
				VALUES ('장소', 'CAFE', 37.5, 127.0, ?, ?, CASE WHEN ? THEN now() END)
				""", status, kakaoPlaceId, checked);
	}

	private Long insertEvidence(Long placeId, String source, String recordId, String scope) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO place_pet_evidence (place_id, source, source_record_id, scope, verified_on)
				VALUES (?, ?, ?, ?, DATE '2022-11-30') RETURNING id
				""", Long.class, placeId, source, recordId, scope);
	}

	private int insertEvidencePet(Long evidenceId, String petType) {
		return jdbcTemplate.update("INSERT INTO place_pet_evidence_pet (evidence_id, pet_type) VALUES (?, ?)",
				evidenceId, petType);
	}

	private int insertPlace(String name, String address) {
		return jdbcTemplate.update("""
				INSERT INTO place (name, category, address, latitude, longitude) VALUES (?, 'CAFE', ?, 37.5, 127.0)
				""", name, address);
	}

	private Long insertPlace(String category) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO place (name, category, latitude, longitude) VALUES ('장소', ?, 37.5, 127.0) RETURNING id
				""", Long.class, category);
	}

	private int insertPet(Long placeId, String petType) {
		return jdbcTemplate.update("INSERT INTO place_allowed_pet (place_id, pet_type) VALUES (?, ?)", placeId,
				petType);
	}

}
