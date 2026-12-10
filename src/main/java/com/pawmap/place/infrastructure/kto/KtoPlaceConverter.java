package com.pawmap.place.infrastructure.kto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.pawmap.place.application.ImportedPlace;
import com.pawmap.place.domain.AccompanyScope;
import com.pawmap.place.domain.Address;
import com.pawmap.place.domain.Location;
import com.pawmap.place.domain.PetDataSource;
import com.pawmap.place.domain.PetPolicyEvidence;
import com.pawmap.place.domain.PetType;
import com.pawmap.place.domain.PlaceCategory;
import com.pawmap.place.domain.PlaceName;
import com.pawmap.place.domain.SourceRecordId;

/**
 * KTO 목록·상세 한 쌍을 가져올 장소로 바꾼다 (설계 문서 "변환 규칙" 1~7). 상태가 없다.
 */
class KtoPlaceConverter {

	private static final Set<String> EXCLUDED_LCLS1 = Set.of("C01");

	/** 면세점(백화점·마트·약국 매장이라 동반 정보가 비어 있다). */
	private static final String EXCLUDED_LCLS2 = "SH04";

	private static final List<String> ASSISTANCE_WORDS = List.of("보조견", "안내견");

	/** 이 중 하나라도 있으면 보조견 말고도 일반 반려견을 받는다는 뜻이다. */
	private static final List<String> GENERAL_WORDS = List.of("전 견종", "반려", "소형견", "중형견", "대형견", "kg");

	private static final DateTimeFormatter BASIC_DATE = DateTimeFormatter.BASIC_ISO_DATE;

	/** 변환 결과. */
	sealed interface Conversion permits Converted, Excluded, Invalid {
	}

	/** 가져올 장소. */
	record Converted(ImportedPlace place) implements Conversion {
	}

	/** 규칙 1로 제외됨. 정상 행이므로 "봤음"으로 센다. */
	record Excluded() implements Conversion {
	}

	/** 필수 값이 없거나 검증에 실패한 행. 사라진 근거 제거를 막기 위해 제외와 구분한다. */
	record Invalid(String reason) implements Conversion {
	}

	/** 규칙 1(목록 단계). 상세를 부르기 전에 걸러낸다. */
	static boolean isCandidate(KtoListItem item) {
		String lcls1 = clean(item.lclsSystm1());
		return !EXCLUDED_LCLS2.equals(clean(item.lclsSystm2())) && (lcls1 == null || !EXCLUDED_LCLS1.contains(lcls1));
	}

	/** modifiedtime(yyyyMMddHHmmss)의 앞 8자리를 날짜로 읽는다. 읽지 못하면 비어 있다. */
	static Optional<LocalDate> parseModifiedDate(String modifiedtime) {
		String cleaned = clean(modifiedtime);
		if (cleaned == null || cleaned.length() < 8) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDate.parse(cleaned.substring(0, 8), BASIC_DATE));
		}
		catch (DateTimeParseException e) {
			return Optional.empty();
		}
	}

	/** 목록 행의 기본 값(contentid·제목·좌표)이 유효한지. 변환기와 같은 검증이라 바뀌지 않은 행도 먼저 걸러낼 수 있다. */
	static boolean hasValidListFields(KtoListItem item) {
		try {
			new SourceRecordId(clean(item.contentid()));
			new PlaceName(clean(item.title()));
			new Location(Double.parseDouble(clean(item.mapy())), Double.parseDouble(clean(item.mapx())));
			return true;
		}
		catch (IllegalArgumentException | NullPointerException e) {
			return false;
		}
	}

	Conversion convert(KtoListItem item, KtoPetDetail detail) {
		String contentId = clean(item.contentid());
		if (contentId == null) {
			return new Invalid("contentid 없음");
		}
		if (detail == null) {
			return new Invalid("상세 없음: " + contentId);
		}
		PlaceName name;
		Address address;
		Location location;
		SourceRecordId recordId;
		LocalDate verifiedOn;
		try {
			name = new PlaceName(clean(item.title()));
			address = address(item);
			location = new Location(Double.parseDouble(clean(item.mapy())), Double.parseDouble(clean(item.mapx())));
			recordId = new SourceRecordId(contentId);
			verifiedOn = parseModifiedDate(item.modifiedtime()).orElseThrow(() -> new IllegalArgumentException("modifiedtime 형식 오류"));
		}
		catch (IllegalArgumentException | NullPointerException | IndexOutOfBoundsException
				| DateTimeParseException e) {
			return new Invalid("값 검증 실패: " + contentId + " (" + e.getMessage() + ")");
		}
		if (!isCandidate(item) || isExcludedByDetail(detail)) {
			return new Excluded();
		}
		try {
			PetPolicyEvidence evidence = PetPolicyEvidence.of(PetDataSource.KTO, recordId,
					EnumSet.of(PetType.DOG), scope(detail.acmpyTypeCd()), clean(detail.acmpyPsblCpam()),
					conditions(detail), null, verifiedOn);
			return new Converted(new ImportedPlace(name, category(item), address, location, false, evidence));
		}
		catch (IllegalArgumentException | NullPointerException e) {
			return new Invalid("값 검증 실패: " + contentId + " (" + e.getMessage() + ")");
		}
	}

	/** 규칙 1(상세 단계). 동반 구분이 없거나 불가이거나, 보조견만 받는 곳. */
	private static boolean isExcludedByDetail(KtoPetDetail detail) {
		String type = clean(detail.acmpyTypeCd());
		if (type == null || type.contains("불가")) {
			return true;
		}
		String pets = clean(detail.acmpyPsblCpam());
		if (pets == null) {
			pets = clean(detail.relaAcdntRiskMtr());
		}
		if (pets == null) {
			return false;
		}
		String text = pets;
		return ASSISTANCE_WORDS.stream().anyMatch(text::contains)
				&& GENERAL_WORDS.stream().noneMatch(text::contains);
	}

	/** 규칙 3. lclsSystm2 기준. */
	private static PlaceCategory category(KtoListItem item) {
		String lcls2 = clean(item.lclsSystm2());
		String lcls1 = clean(item.lclsSystm1());
		if (lcls1 == null && lcls2 != null && lcls2.length() >= 2) {
			lcls1 = lcls2.substring(0, 2);
		}
		if ("FD05".equals(lcls2)) {
			return PlaceCategory.CAFE;
		}
		if ("FD".equals(lcls1)) {
			return PlaceCategory.RESTAURANT;
		}
		if ("AC".equals(lcls1)) {
			return PlaceCategory.ACCOMMODATION;
		}
		if ("NA04".equals(lcls2) || "VE03".equals(lcls2)) {
			return PlaceCategory.PARK;
		}
		if ("VE06".equals(lcls2) || "VE07".equals(lcls2) || "HS02".equals(lcls2)) {
			return PlaceCategory.CULTURE;
		}
		return PlaceCategory.TOURIST_SPOT;
	}

	/** 규칙 5. */
	private static AccompanyScope scope(String type) {
		String cleaned = clean(type);
		if (cleaned == null) {
			return AccompanyScope.UNKNOWN;
		}
		if (cleaned.contains("전구역")) {
			return AccompanyScope.ALL_AREAS;
		}
		if (cleaned.contains("일부구역")) {
			return AccompanyScope.PARTIAL;
		}
		return AccompanyScope.UNKNOWN;
	}

	/** 규칙 6. 준비물과 기타 정보를 " / "로 잇고 빈 것은 생략한다. */
	private static String conditions(KtoPetDetail detail) {
		String joined = Stream.of(clean(detail.acmpyNeedMtr()), clean(detail.etcAcmpyInfo()))
			.filter(s -> s != null)
			.reduce((a, b) -> a + " / " + b)
			.orElse(null);
		return joined;
	}

	/** 규칙 7. addr1에 addr2를 공백으로 잇는다. */
	private static Address address(KtoListItem item) {
		String addr1 = clean(item.addr1());
		String addr2 = clean(item.addr2());
		if (addr1 == null) {
			return null;
		}
		return new Address(addr2 == null ? addr1 : addr1 + " " + addr2);
	}

	private static String clean(String text) {
		if (text == null) {
			return null;
		}
		String stripped = text.strip();
		return stripped.isEmpty() ? null : stripped;
	}

}
