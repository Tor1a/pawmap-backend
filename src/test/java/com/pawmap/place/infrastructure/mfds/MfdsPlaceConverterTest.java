package com.pawmap.place.infrastructure.mfds;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Candidate;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Excluded;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.Invalid;
import com.pawmap.place.infrastructure.mfds.MfdsPlaceConverter.RowCheck;

class MfdsPlaceConverterTest {

	private static final String ADDR = "서울특별시 마포구 백범로 132";

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

	private static MfdsListRow row(String name, String industry, String address) {
		return new MfdsListRow(name, industry, address);
	}

	private static MfdsBusiness biz(String address, String x, String y, String yn, String closedOn, String updated) {
		return new MfdsBusiness("L1", "카페 A", "휴게음식점", address, x, y, yn, closedOn, updated);
	}

	private static MfdsBusiness open(String address) {
		return biz(address, "126.9167564", "37.555379", "Y", "", "2026-12-09 17:00:39.555505");
	}

	@Test
	void industryMapsToCategory() {
		assertThat(((Candidate) MfdsPlaceConverter.check(row("가", "일반음식점", ADDR))).category())
			.isEqualTo(PlaceCategory.RESTAURANT);
		assertThat(((Candidate) MfdsPlaceConverter.check(row("가", "휴게음식점", ADDR))).category())
			.isEqualTo(PlaceCategory.CAFE);
		assertThat(((Candidate) MfdsPlaceConverter.check(row("가", "제과점영업", ADDR))).category())
			.isEqualTo(PlaceCategory.CAFE);
		assertThat(MfdsPlaceConverter.check(row("가", "단란주점", ADDR))).isInstanceOf(Excluded.class);
		assertThat(MfdsPlaceConverter.check(row("", "일반음식점", ADDR))).isInstanceOf(Invalid.class);
		assertThat(MfdsPlaceConverter.check(row("가", " ", ADDR))).isInstanceOf(Invalid.class);
		assertThat(MfdsPlaceConverter.check(row("가", "일반음식점", null))).isInstanceOf(Invalid.class);
	}

	@Test
	void recordIdCollapsesWhitespace() {
		RowCheck check = MfdsPlaceConverter.check(row(" 카페  A ", "휴게음식점", "서울 마포구  백범로 1"));
		assertThat(((Candidate) check).recordId()).isEqualTo("카페 A|서울 마포구 백범로 1");
		assertThat(MfdsPlaceConverter.check(row("가".repeat(190), "휴게음식점", "나".repeat(20))))
			.isInstanceOf(Invalid.class);
	}

	@Test
	void nameLongerThanPlaceNameLimitIsInvalid() {
		assertThat(MfdsPlaceConverter.check(row("가".repeat(101), "휴게음식점", ADDR))).isInstanceOf(Invalid.class);
		assertThat(MfdsPlaceConverter.check(row("가".repeat(100), "휴게음식점", ADDR))).isInstanceOf(Candidate.class);
	}

	@Test
	void normalizeAddressCutsAtCommaOrParen() {
		assertThat(MfdsPlaceConverter.normalizeAddress("서울특별시 마포구 백범로 132(1층 염리동)"))
			.isEqualTo("서울특별시마포구백범로132");
		assertThat(MfdsPlaceConverter.normalizeAddress("서울특별시 마포구 백범로 132, 1층"))
			.isEqualTo("서울특별시마포구백범로132");
		assertThat(MfdsPlaceConverter.normalizeAddress(ADDR)).isEqualTo("서울특별시마포구백범로132");
	}

	@Test
	void matchRequiresYesOpenAndSameAddress() {
		MfdsListRow r = row("카페 A", "휴게음식점", ADDR);
		MfdsBusiness good = open(ADDR + "(1층)");
		assertThat(MfdsPlaceConverter.match(r, List.of(biz(ADDR, "126.9", "37.5", "Y", "20200101", "")))).isEmpty();
		assertThat(MfdsPlaceConverter.match(r, List.of(biz(ADDR, "126.9", "37.5", "N", "", "")))).isEmpty();
		assertThat(MfdsPlaceConverter.match(r, List.of(biz(ADDR, "126.9", "37.5", "", "", "")))).isEmpty();
		assertThat(MfdsPlaceConverter.match(r, List.of(good))).contains(good);
	}

	@Test
	void multipleYesRowsPickAddressMatch() {
		MfdsListRow r = row("카페 A", "휴게음식점", ADDR);
		MfdsBusiness same = open(ADDR);
		MfdsBusiness other = open("서울특별시 마포구 다른길 1");
		assertThat(MfdsPlaceConverter.match(r, List.of(other, same))).contains(same);
		assertThat(MfdsPlaceConverter.match(r, List.of(open(ADDR), open(ADDR + ", 2층")))).isEmpty();
	}

	@Test
	void badCoordinatesUnmatched() {
		MfdsListRow r = row("카페 A", "휴게음식점", ADDR);
		for (String bad : new String[] { "", "abc", "0" }) {
			assertThat(MfdsPlaceConverter.match(r, List.of(biz(ADDR, bad, bad, "Y", "", "")))).isEmpty();
		}
		assertThat(MfdsPlaceConverter.match(r, List.of(biz(ADDR, null, null, "Y", "", "")))).isEmpty();
	}

	@Test
	void twoCandidatesOneWithoutCoordinatesIsUnmatched() {
		MfdsListRow r = row("카페 A", "휴게음식점", ADDR);
		MfdsBusiness noCoords = biz(ADDR, "", "", "Y", "", "");
		assertThat(MfdsPlaceConverter.match(r, List.of(open(ADDR), noCoords))).isEmpty();
	}

	@Test
	void toPlaceUsesWgs84AndDogCat() {
		Candidate c = (Candidate) MfdsPlaceConverter.check(row("카페 A", "휴게음식점", ADDR));
		ImportedPlace place = MfdsPlaceConverter.toPlace(c, open(ADDR), null, TODAY);
		assertThat(place.location().lat()).isEqualTo(37.555379);
		assertThat(place.location().lng()).isEqualTo(126.9167564);
		assertThat(place.name().value()).isEqualTo("카페 A");
		assertThat(place.address().value()).isEqualTo(ADDR);
		assertThat(place.category()).isEqualTo(PlaceCategory.CAFE);
		assertThat(place.petDedicated()).isFalse();
		assertThat(place.evidence().allowedPets()).isEqualTo(Set.of(PetType.DOG, PetType.CAT));
		assertThat(place.evidence().scope()).isEqualTo(AccompanyScope.UNKNOWN);
		assertThat(place.evidence().source()).isEqualTo(PetDataSource.MFDS);
		assertThat(place.evidence().sourceRecordId().value()).isEqualTo(c.recordId());
	}

	@Test
	void verifiedOnFallbacks() {
		Candidate c = (Candidate) MfdsPlaceConverter.check(row("카페 A", "휴게음식점", ADDR));
		LocalDate base = LocalDate.of(2026, 12, 1);
		assertThat(MfdsPlaceConverter.toPlace(c, open(ADDR), base, TODAY).evidence().verifiedOn())
			.isEqualTo(LocalDate.of(2026, 12, 9));
		MfdsBusiness noUpdate = biz(ADDR, "126.9167564", "37.555379", "Y", "", "");
		assertThat(MfdsPlaceConverter.toPlace(c, noUpdate, base, TODAY).evidence().verifiedOn()).isEqualTo(base);
		assertThat(MfdsPlaceConverter.toPlace(c, noUpdate, null, TODAY).evidence().verifiedOn()).isEqualTo(TODAY);
	}

}
