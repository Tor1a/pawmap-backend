package com.pawmap.place.infrastructure.kcisa;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import com.pawmap.place.application.FetchedPlaces;
import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PlaceCategory;

import static org.assertj.core.api.Assertions.assertThat;

class KcisaFacilityConverterTest {

	private final KcisaFacilityConverter converter = new KcisaFacilityConverter();

	/** 기본값: 카페, 동반 Y, 서울 좌표, 해당없음. */
	private static Row row() {
		return new Row("테스트카페", "카페", "37.5665", "126.9780", "서울특별시 중구 세종대로 110", "서울특별시 중구 태평로1가 31",
				"카페", "Y", "해당없음", "해당없음", "해당없음", "해당없음", "2025-03-24");
	}

	private record Row(String name, String category, String lat, String lng, String road, String lot,
			String description, String accompany, String dedicated, String size, String restrictions, String fee,
			String writtenOn) {

		Row name(String v) { return new Row(v, category, lat, lng, road, lot, description, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row category(String v) { return new Row(name, v, lat, lng, road, lot, description, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row lat(String v) { return new Row(name, category, v, lng, road, lot, description, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row road(String v) { return new Row(name, category, lat, lng, v, lot, description, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row lot(String v) { return new Row(name, category, lat, lng, road, v, description, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row description(String v) { return new Row(name, category, lat, lng, road, lot, v, accompany, dedicated, size, restrictions, fee, writtenOn); }
		Row accompany(String v) { return new Row(name, category, lat, lng, road, lot, description, v, dedicated, size, restrictions, fee, writtenOn); }
		Row dedicated(String v) { return new Row(name, category, lat, lng, road, lot, description, accompany, v, size, restrictions, fee, writtenOn); }
		Row size(String v) { return new Row(name, category, lat, lng, road, lot, description, accompany, dedicated, v, restrictions, fee, writtenOn); }
		Row restrictions(String v) { return new Row(name, category, lat, lng, road, lot, description, accompany, dedicated, size, v, fee, writtenOn); }
		Row fee(String v) { return new Row(name, category, lat, lng, road, lot, description, accompany, dedicated, size, restrictions, v, writtenOn); }
		Row writtenOn(String v) { return new Row(name, category, lat, lng, road, lot, description, accompany, dedicated, size, restrictions, fee, v); }

		KcisaFacilityRow build() {
			return new KcisaFacilityRow(name, category, lat, lng, road, lot, description, accompany, dedicated, size,
					restrictions, fee, writtenOn);
		}

	}

	private FetchedPlaces convert(Row... rows) {
		return converter.convert(java.util.Arrays.stream(rows).map(Row::build).toList());
	}

	private ImportedPlace only(Row row) {
		FetchedPlaces result = convert(row);
		assertThat(result.places()).hasSize(1);
		return result.places().get(0);
	}

	@Test
	void 문화_여가_카테고리이고_동반_Y인_행만_가져온다() {
		FetchedPlaces result = convert(row().name("카페A"), row().name("약국").category("동물약국"),
				row().name("박물관B").category("박물관").accompany("N"));

		assertThat(result.places()).extracting(p -> p.name().value()).containsExactly("카페A");
		assertThat(result.excluded()).isEqualTo(2);
	}

	@ParameterizedTest
	@ValueSource(strings = { "N", "n", "정보없음" })
	void 동반이_Y가_아닌_값이면_제외한다(String accompany) {
		FetchedPlaces result = convert(row().accompany(accompany));

		assertThat(result.places()).isEmpty();
		assertThat(result.excluded()).isEqualTo(1);
		assertThat(result.invalid()).isZero();
	}

	@Test
	void 대상이_아닌_카테고리는_제외한다() {
		FetchedPlaces result = convert(row().category("동물병원"));

		assertThat(result.places()).isEmpty();
		assertThat(result.excluded()).isEqualTo(1);
		assertThat(result.invalid()).isZero();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "   " })
	void 시설명이_비어_있으면_invalid다(String name) {
		assertMissingRequiredFieldIsInvalid(row().name(name));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "   " })
	void 카테고리3이_비어_있으면_invalid다(String category) {
		assertMissingRequiredFieldIsInvalid(row().category(category));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "   " })
	void 동반_정보가_비어_있으면_invalid다(String accompany) {
		assertMissingRequiredFieldIsInvalid(row().accompany(accompany));
	}

	@Test
	void 필수_값이_비어_있으면_제외_대상_카테고리여도_invalid다() {
		assertMissingRequiredFieldIsInvalid(row().category("동물약국").accompany(" "));
		assertMissingRequiredFieldIsInvalid(row().name(null).accompany("N"));
	}

	private void assertMissingRequiredFieldIsInvalid(Row row) {
		FetchedPlaces result = convert(row);

		assertThat(result.places()).isEmpty();
		assertThat(result.invalid()).isEqualTo(1);
		assertThat(result.excluded()).isZero();
	}

	@Test
	void 고양이카페는_가져오지_않는다() {
		FetchedPlaces result = convert(row().name("가게1").description("고양이 카페"),
				row().name("가게2").description("애견카페, 상주묘 있음"), row().name("냥다방"), row().name("나비야 캣카페"),
				row().name("고양이정원"), row().name("강아지카페"));

		assertThat(result.places()).extracting(p -> p.name().value()).containsExactly("강아지카페");
		assertThat(result.excluded()).isEqualTo(5);
	}

	@ParameterizedTest
	@ValueSource(strings = { "2Cats", "CAT HOUSE", "블랙캣" })
	void 이름에_cat이_있는_카페는_애견카페라고_해도_가져오지_않는다(String name) {
		FetchedPlaces result = convert(row().name(name).description("애견카페"));

		assertThat(result.places()).isEmpty();
		assertThat(result.excluded()).isEqualTo(1);
	}

	@Test
	void 펜션_이름에_냥이_있어도_가져온다() {
		ImportedPlace place = only(row().name("냥냥펜션").category("펜션"));

		assertThat(place.category()).isEqualTo(PlaceCategory.ACCOMMODATION);
	}

	@Test
	void 동반_Y는_DOG다() {
		assertThat(only(row()).evidence().allowedPets()).containsExactly(PetType.DOG);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "5kg 미만 강아지, 고양이 입실 가능||", "|소형, 고양이|" })
	void 고양이를_허용하는_문장이면_CAT을_더한다(String restrictions, String size) {
		Row base = row();
		Row r = restrictions != null ? base.restrictions(restrictions) : base.size(size);

		assertThat(only(r).evidence().allowedPets()).containsExactlyInAnyOrder(PetType.DOG, PetType.CAT);
	}

	@ParameterizedTest
	@ValueSource(strings = { "고양이 불가, 객실당 최대 2마리", "목줄, 입마개, 고양이 입실 불가" })
	void 고양이_불가면_DOG만이다(String restrictions) {
		assertThat(only(row().restrictions(restrictions)).evidence().allowedPets()).containsExactly(PetType.DOG);
	}

	@ParameterizedTest
	@ValueSource(strings = { "야외만 반려동물 동반 가능", "실외만 동반 가능", "1층 야외테라스만 가능", "대형견 외부 공간만 가능", "루프탑 외 입장 불가",
			"실내, 루프탑 불가" })
	void 장소를_한정하는_제한사항은_PARTIAL이다(String restrictions) {
		assertThat(only(row().restrictions(restrictions)).evidence().scope()).isEqualTo(AccompanyScope.PARTIAL);
	}

	@ParameterizedTest
	@ValueSource(strings = { "목줄, 배변봉투", "객실당 최대 2마리", "실내 목줄 필수", "실내 목줄 필수, 맹견 입장 불가", "중형견 및 대형견 입마개 필수, 실내는 안아서 입장, 일부 매장은 입장 불가", "제한사항 없음", "해당없음",
			"캠핑 사이트 1만원 추가", "좌석 이용 시 1만원", "야외 이용 시 만약 우천이면 취소", "정원 산책은 원하는 만큼" })
	void 그_외는_UNKNOWN이다(String restrictions) {
		assertThat(only(row().restrictions(restrictions)).evidence().scope()).isEqualTo(AccompanyScope.UNKNOWN);
	}

	@Test
	void 카테고리를_바꾼다() {
		assertThat(only(row().category("카페")).category()).isEqualTo(PlaceCategory.CAFE);
		assertThat(only(row().category("식당")).category()).isEqualTo(PlaceCategory.RESTAURANT);
		assertThat(only(row().category("펜션")).category()).isEqualTo(PlaceCategory.ACCOMMODATION);
		assertThat(only(row().category("호텔")).category()).isEqualTo(PlaceCategory.ACCOMMODATION);
		assertThat(only(row().category("박물관")).category()).isEqualTo(PlaceCategory.CULTURE);
		assertThat(only(row().category("미술관")).category()).isEqualTo(PlaceCategory.CULTURE);
		assertThat(only(row().category("문예회관")).category()).isEqualTo(PlaceCategory.CULTURE);
		assertThat(only(row().category("여행지").description("관광지")).category()).isEqualTo(PlaceCategory.TOURIST_SPOT);
		assertThat(only(row().category("여행지").description("공원, 산책로")).category()).isEqualTo(PlaceCategory.PARK);
		assertThat(only(row().category("여행지").description("올림픽공원, 광장")).category())
			.isEqualTo(PlaceCategory.TOURIST_SPOT);
	}

	@Test
	void 애견카페와_반려동물_전용은_petDedicated다() {
		assertThat(only(row().description("애견카페, 운동장")).petDedicated()).isTrue();
		assertThat(only(row().category("펜션").dedicated("반려동물 전용")).petDedicated()).isTrue();
		assertThat(only(row().category("여행지").description("관광지")).petDedicated()).isFalse();
	}

	@Test
	void 원문_문장을_담고_해당없음은_비운다() {
		var evidence = only(row().size("10kg 이하").restrictions("목줄").fee("10,000원").writtenOn("2024-05-01")).evidence();

		assertThat(evidence.sizeLimit()).contains("10kg 이하");
		assertThat(evidence.conditions()).contains("목줄");
		assertThat(evidence.extraFee()).contains("10,000원");
		assertThat(evidence.verifiedOn()).isEqualTo(LocalDate.of(2024, 5, 1));

		var placeholders = only(row().size("해당없음").restrictions("정보없음").fee("해당없음")).evidence();
		assertThat(placeholders.sizeLimit()).isEmpty();
		assertThat(placeholders.conditions()).isEmpty();
		assertThat(placeholders.extraFee()).isEmpty();

		var kept = only(row().restrictions("제한사항 없음").fee("없음")).evidence();
		assertThat(kept.conditions()).contains("제한사항 없음");
		assertThat(kept.extraFee()).contains("없음");
	}

	@Test
	void 원본_레코드_ID는_이름과_주소로_만든다() {
		FetchedPlaces result = convert(row().name(" 남이섬 ").road("강원도 춘천시  남산면 남이섬길 1"));

		assertThat(result.seenRecordIds()).containsExactly("남이섬|강원도 춘천시 남산면 남이섬길 1");
		assertThat(result.places().get(0).evidence().sourceRecordId().value())
			.isEqualTo("남이섬|강원도 춘천시 남산면 남이섬길 1");
	}

	@Test
	void 도로명주소가_없으면_지번주소를_쓴다() {
		FetchedPlaces result = convert(row().name("날아라멍멍").road(null).lot("충청남도 아산시 탕정면 매곡리 111-17"));

		assertThat(result.seenRecordIds()).containsExactly("날아라멍멍|충청남도 아산시 탕정면 매곡리 111-17");
		assertThat(result.places().get(0).address().value()).isEqualTo("충청남도 아산시 탕정면 매곡리 111-17");
	}

	@Test
	void 주소가_둘_다_없으면_주소_없이_가져온다() {
		ImportedPlace place = only(row().road(null).lot(" "));

		assertThat(place.address()).isNull();
	}

	@Test
	void 같은_원본_레코드는_최종작성일이_늦은_행만_쓴다() {
		FetchedPlaces result = convert(row().writtenOn("2022-01-01"), row().writtenOn("2025-01-01"));
		FetchedPlaces reversed = convert(row().writtenOn("2025-01-01"), row().writtenOn("2022-01-01"));

		assertThat(result.places()).hasSize(1);
		assertThat(result.places().get(0).evidence().verifiedOn()).isEqualTo(LocalDate.of(2025, 1, 1));
		assertThat(result.excluded()).isEqualTo(1);
		assertThat(reversed.places().get(0).evidence().verifiedOn()).isEqualTo(LocalDate.of(2025, 1, 1));
		assertThat(reversed.excluded()).isEqualTo(1);
	}

	@Test
	void 최종작성일이_같으면_먼저_나온_행을_쓴다() {
		FetchedPlaces result = convert(row().restrictions("첫째").writtenOn("2025-01-01"),
				row().restrictions("둘째").writtenOn("2025-01-01"));

		assertThat(result.places()).hasSize(1);
		assertThat(result.places().get(0).evidence().conditions()).contains("첫째");
		assertThat(result.excluded()).isEqualTo(1);
	}

	@Test
	void 값이_잘못된_행은_건너뛰고_받은_ID에는_넣는다() {
		FetchedPlaces result = convert(row().name("나쁜위도").lat("abc"));

		assertThat(result.invalid()).isEqualTo(1);
		assertThat(result.places()).isEmpty();
		assertThat(result.seenRecordIds()).containsExactly("나쁜위도|서울특별시 중구 세종대로 110");
	}

	@Test
	void 좌표_범위와_날짜가_잘못된_행도_invalid다() {
		FetchedPlaces result = convert(row().name("범위").lat("91"), row().name("날짜").writtenOn("2025/01/01"),
				row().name("날짜없음").writtenOn(null));

		assertThat(result.invalid()).isEqualTo(3);
		assertThat(result.places()).isEmpty();
	}

	@Test
	void ID가_200자를_넘으면_invalid이고_받은_ID에는_넣지_않는다() {
		FetchedPlaces result = convert(row().name("가".repeat(100)).road("나".repeat(150)));

		assertThat(result.invalid()).isEqualTo(1);
		assertThat(result.places()).isEmpty();
		assertThat(result.seenRecordIds()).isEmpty();
	}

	@Test
	void rawRows는_원본_행_수다() {
		FetchedPlaces result = convert(row().name("a"), row().name("b").accompany("N"), row().name("c").lat("x"));

		assertThat(result.rawRows()).isEqualTo(3);
		assertThat(result.excluded()).isEqualTo(1);
		assertThat(result.invalid()).isEqualTo(1);
		assertThat(result.places()).hasSize(1);
		assertThat(result.seenRecordIds()).isEqualTo(Set.of("a|서울특별시 중구 세종대로 110", "c|서울특별시 중구 세종대로 110"));
	}

	@Test
	void 한글_키_JSON을_행으로_읽고_모르는_키는_무시한다() {
		String json = """
				{"시설명":"남이섬","카테고리3":"여행지","위도":"37.79","경도":"127.52","도로명주소":"강원도 춘천시 남이섬길 1",
				 "지번주소":null,"기본 정보_장소설명":"공원","반려동물 동반 가능정보":"Y","반려동물 전용 정보":"해당없음",
				 "입장 가능 동물 크기":"모두 가능","반려동물 제한사항":"목줄","애견 동반 추가 요금":"없음","최종작성일":"2025-03-24",
				 "우편번호":10598,"장소(실외)여부":"Y","모르는키":"x"}
				""";

		KcisaFacilityRow parsed = JsonMapper.builder().build().readValue(json, KcisaFacilityRow.class);

		assertThat(parsed.name()).isEqualTo("남이섬");
		assertThat(parsed.accompany()).isEqualTo("Y");
		assertThat(parsed.restrictions()).isEqualTo("목줄");
		assertThat(parsed.writtenOn()).isEqualTo("2025-03-24");
		assertThat(converter.convert(List.of(parsed)).places()).hasSize(1);
	}

}
