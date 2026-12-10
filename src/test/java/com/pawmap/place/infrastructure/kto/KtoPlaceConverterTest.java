package com.pawmap.place.infrastructure.kto;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Conversion;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Converted;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Excluded;
import com.pawmap.place.infrastructure.kto.KtoPlaceConverter.Invalid;

import static org.assertj.core.api.Assertions.assertThat;

class KtoPlaceConverterTest {

	private final KtoPlaceConverter converter = new KtoPlaceConverter();

	private static KtoListItem item(String lcls2) {
		return new KtoListItem("125266", "테스트 장소", "서울특별시 중구 세종대로 110", "1층", "126.9780", "37.5665",
				"20260316103559", lcls2.substring(0, 2), lcls2, lcls2 + "01");
	}

	private static KtoListItem item() {
		return item("FD05");
	}

	private static KtoPetDetail detail(String type, String cpam, String need, String etc) {
		return new KtoPetDetail("125266", type, cpam, need, etc, null);
	}

	private static KtoPetDetail detail() {
		return detail("전구역 동반가능", "5kg 이하 동반 가능(이동장 이용 필수)", "목줄 착용,이동장(켄넬)사용", "기타");
	}

	private ImportedPlace converted(Conversion conversion) {
		assertThat(conversion).isInstanceOf(Converted.class);
		return ((Converted) conversion).place();
	}

	@ParameterizedTest
	@CsvSource({ "FD05,CAFE", "FD01,RESTAURANT", "AC03,ACCOMMODATION", "NA04,PARK", "VE03,PARK", "VE06,CULTURE",
			"VE07,CULTURE", "HS02,CULTURE", "NA01,TOURIST_SPOT", "EX01,TOURIST_SPOT", "LS02,TOURIST_SPOT", "SH06,TOURIST_SPOT",
			"EV01,TOURIST_SPOT" })
	void categoryMapping(String lcls2, PlaceCategory expected) {
		assertThat(converted(converter.convert(item(lcls2), detail())).category()).isEqualTo(expected);
	}

	@Test
	void isCandidateExcludesDutyFreeAndCourseOnly() {
		assertThat(KtoPlaceConverter.isCandidate(item("SH04"))).isFalse();
		assertThat(KtoPlaceConverter.isCandidate(item("SH06"))).isTrue();
		assertThat(KtoPlaceConverter.isCandidate(item("SH02"))).isTrue();
		assertThat(KtoPlaceConverter.isCandidate(item("EV01"))).isTrue();
		assertThat(KtoPlaceConverter.isCandidate(new KtoListItem("1", "t", "a", null, "126", "37", "20260316",
				"C01", "C0112", "C011201"))).isFalse();
		assertThat(KtoPlaceConverter.isCandidate(item("AC03"))).isTrue();
	}

	@ParameterizedTest
	@CsvSource({ "전구역 동반가능,ALL_AREAS", "일부구역 동반가능,PARTIAL", "기타,UNKNOWN" })
	void scopeMapping(String type, AccompanyScope expected) {
		var place = converted(converter.convert(item(), detail(type, "소형견", null, null)));
		assertThat(place.evidence().scope()).isEqualTo(expected);
	}

	@Test
	void assistanceDogOnlyExcludedAndNotSeen() {
		assertThat(converter.convert(item(), detail("전구역 동반가능", "보조견 동반 입장 가능", null, null)))
			.isInstanceOf(Excluded.class);
		assertThat(converter.convert(item(), detail("전구역 동반가능", "전 견종 동반 가능(보조견 포함)", null, null)))
			.isInstanceOf(Converted.class);
	}

	@Test
	void assistanceDogFallsBackToRiskText() {
		var d = new KtoPetDetail("125266", "전구역 동반가능", "", null, null, "안내견만 가능");
		assertThat(converter.convert(item(), d)).isInstanceOf(Excluded.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "동반불가" })
	void emptyOrForbiddenTypeExcluded(String type) {
		assertThat(converter.convert(item(), detail(type, "소형견", null, null))).isInstanceOf(Excluded.class);
	}

	@Test
	void evidenceFields() {
		ImportedPlace place = converted(converter.convert(item(), detail()));
		assertThat(place.evidence().source()).isEqualTo(PetDataSource.KTO);
		assertThat(place.evidence().sourceRecordId().value()).isEqualTo("125266");
		assertThat(place.evidence().allowedPets()).isEqualTo(Set.of(PetType.DOG));
		assertThat(place.evidence().sizeLimit()).contains("5kg 이하 동반 가능(이동장 이용 필수)");
		assertThat(place.evidence().conditions()).contains("목줄 착용,이동장(켄넬)사용 / 기타");
		assertThat(place.evidence().extraFee()).isEmpty();
		assertThat(place.evidence().verifiedOn()).isEqualTo(LocalDate.of(2026, 3, 16));
		assertThat(place.petDedicated()).isFalse();
		assertThat(place.location().lat()).isEqualTo(37.5665);
		assertThat(place.location().lng()).isEqualTo(126.9780);
		assertThat(place.address().value()).isEqualTo("서울특별시 중구 세종대로 110 1층");
		assertThat(place.name().value()).isEqualTo("테스트 장소");
	}

	@Test
	void conditionsOmitBlankPart() {
		ImportedPlace place = converted(converter.convert(item(), detail("전구역 동반가능", "소형견", "", "기타")));
		assertThat(place.evidence().conditions()).contains("기타");
	}

	@ParameterizedTest
	@CsvSource(value = { "'',37.5", "abc,37.5", "126.9,95" })
	void badCoordinatesInvalid(String mapx, String mapy) {
		var bad = new KtoListItem("1", "t", "a", null, mapx, mapy, "20260316103559", "FD", "FD05", "FD0501");
		assertThat(converter.convert(bad, detail())).isInstanceOf(Invalid.class);
	}

	@Test
	void missingTitleOrIdInvalid() {
		assertThat(converter.convert(new KtoListItem("1", "", "a", null, "126.9", "37.5", "20260316103559", "FD",
				"FD05", "FD0501"), detail())).isInstanceOf(Invalid.class);
		assertThat(converter.convert(new KtoListItem("", "t", "a", null, "126.9", "37.5", "20260316103559", "FD",
				"FD05", "FD0501"), detail())).isInstanceOf(Invalid.class);
	}

}
