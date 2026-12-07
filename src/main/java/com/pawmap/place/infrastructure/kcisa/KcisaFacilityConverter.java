package com.pawmap.place.infrastructure.kcisa;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.pawmap.place.application.FetchedPlaces;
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
 * KCISA 원본 행을 가져올 장소로 바꾼다 (설계 문서 "변환 규칙" 1~12). 상태가 없다.
 */
public class KcisaFacilityConverter {

	private static final Map<String, PlaceCategory> CATEGORIES = Map.of(
			"카페", PlaceCategory.CAFE,
			"식당", PlaceCategory.RESTAURANT,
			"펜션", PlaceCategory.ACCOMMODATION,
			"호텔", PlaceCategory.ACCOMMODATION,
			"여행지", PlaceCategory.TOURIST_SPOT,
			"박물관", PlaceCategory.CULTURE,
			"미술관", PlaceCategory.CULTURE,
			"문예회관", PlaceCategory.CULTURE);

	private static final Pattern CAT_CAFE_DESCRIPTION = Pattern.compile("고양이 카페|상주묘");

	private static final Pattern CAT_CAFE_NAME = Pattern.compile("고양이|캣|냥|(?i:cat)");

	/** "만원·만약·만큼"의 만은 한정이 아니다 */
	private static final Pattern PARTIAL_PLACE_ONLY = Pattern
		.compile("(야외|실외|테라스|루프탑|외부|1층|산책로|정원|좌석|사이트).*만(?![원약큼])");

	private static final Pattern PARTIAL_EXCEPT = Pattern.compile("외 입장 불가");

	private static final String PLACEHOLDER_NONE = "해당없음";

	private static final String PLACEHOLDER_UNKNOWN = "정보없음";

	public FetchedPlaces convert(List<KcisaFacilityRow> rows) {
		Map<String, Candidate> chosen = new LinkedHashMap<>();
		Set<String> seen = new HashSet<>();
		int excluded = 0;
		int invalid = 0;
		for (KcisaFacilityRow row : rows) {
			if (missesRequiredField(row)) {
				invalid++;
				continue;
			}
			PlaceCategory category = includedCategory(row);
			if (category == null) {
				excluded++;
				continue;
			}
			String recordId = recordId(row);
			if (recordId.length() > SourceRecordId.MAX_LENGTH) {
				invalid++;
				continue;
			}
			seen.add(recordId);
			Candidate candidate;
			try {
				candidate = new Candidate(toPlace(row, category, recordId));
			}
			catch (IllegalArgumentException | NullPointerException | DateTimeParseException e) {
				invalid++;
				continue;
			}
			Candidate existing = chosen.get(recordId);
			if (existing == null) {
				chosen.put(recordId, candidate);
			}
			else {
				excluded++;
				if (candidate.verifiedOn().isAfter(existing.verifiedOn())) {
					chosen.put(recordId, candidate);
				}
			}
		}
		List<ImportedPlace> places = new ArrayList<>();
		chosen.values().forEach(c -> places.add(c.place()));
		return new FetchedPlaces(places, seen, rows.size(), excluded, invalid);
	}

	/**
	 * 규칙 12. 시설명·카테고리3·동반 정보 중 하나라도 비어 있으면 가져올지 판단할 수 없는 깨진 행이다. 제외가 아니라 값
	 * 검증 실패로 세어, 예전에 정상이던 장소가 이 행 때문에 지워지지 않게 한다.
	 */
	private static boolean missesRequiredField(KcisaFacilityRow row) {
		return clean(row.name()) == null || clean(row.category()) == null || clean(row.accompany()) == null;
	}

	/** 규칙 1·2. 가져올 행이면 카테고리, 아니면 null. 필수 값은 {@link #missesRequiredField} 로 먼저 확인했다. */
	private static PlaceCategory includedCategory(KcisaFacilityRow row) {
		String category3 = clean(row.category());
		if (!CATEGORIES.containsKey(category3) || !"Y".equals(clean(row.accompany()))) {
			return null;
		}
		if (category3.equals("카페") && isCatCafe(row)) {
			return null;
		}
		if (category3.equals("여행지") && "공원".equals(firstClause(row.description()))) {
			return PlaceCategory.PARK;
		}
		return CATEGORIES.get(category3);
	}

	private static boolean isCatCafe(KcisaFacilityRow row) {
		String description = row.description() == null ? "" : row.description();
		String name = row.name() == null ? "" : row.name();
		return CAT_CAFE_DESCRIPTION.matcher(description).find() || CAT_CAFE_NAME.matcher(name).find();
	}

	private static String firstClause(String text) {
		if (text == null) {
			return null;
		}
		return text.split(",", -1)[0].strip();
	}

	private static String recordId(KcisaFacilityRow row) {
		String name = clean(row.name());
		String address = address(row);
		return name + "|" + (address == null ? "" : address);
	}

	private static String address(KcisaFacilityRow row) {
		String road = clean(row.roadAddress());
		return road != null ? road : clean(row.lotAddress());
	}

	private static ImportedPlace toPlace(KcisaFacilityRow row, PlaceCategory category, String recordId) {
		PlaceName name = new PlaceName(clean(row.name()));
		String addressText = address(row);
		Address address = addressText == null ? null : new Address(addressText);
		Location location = new Location(Double.parseDouble(row.latitude().strip()),
				Double.parseDouble(row.longitude().strip()));
		boolean dedicated = "반려동물 전용".equals(clean(row.dedicatedInfo()))
				|| (row.description() != null && row.description().contains("애견카페"));
		PetPolicyEvidence evidence = PetPolicyEvidence.of(PetDataSource.KCISA, new SourceRecordId(recordId),
				allowedPets(row), scope(row.restrictions()), sentence(row.sizeLimit()), sentence(row.restrictions()),
				sentence(row.extraFee()), LocalDate.parse(row.writtenOn().strip()));
		return new ImportedPlace(name, category, address, location, dedicated, evidence);
	}

	/** 규칙 3. */
	private static Set<PetType> allowedPets(KcisaFacilityRow row) {
		Set<PetType> pets = EnumSet.of(PetType.DOG);
		for (String text : new String[] { row.description(), row.restrictions(), row.sizeLimit() }) {
			if (text == null) {
				continue;
			}
			for (String clause : text.split(",")) {
				if (clause.contains("고양이") && !clause.contains("불가")) {
					pets.add(PetType.CAT);
				}
			}
		}
		return pets;
	}

	/** 규칙 4. */
	private static AccompanyScope scope(String restrictions) {
		if (restrictions == null) {
			return AccompanyScope.UNKNOWN;
		}
		String[] clauses = restrictions.split(",");
		boolean indoorListed = false;
		for (String raw : clauses) {
			String clause = raw.strip();
			if (PARTIAL_PLACE_ONLY.matcher(clause).find() || PARTIAL_EXCEPT.matcher(clause).find()
					|| (clause.contains("실내") && clause.contains("불가"))) {
				return AccompanyScope.PARTIAL;
			}
			// "실내, 루프탑 불가"는 실내와 루프탑이 함께 불가라는 나열이다: 정확히 "실내"인 구절 뒤에 "불가" 구절이 온다
			if (indoorListed && clause.contains("불가")) {
				return AccompanyScope.PARTIAL;
			}
			if (clause.equals("실내")) {
				indoorListed = true;
			}
		}
		return AccompanyScope.UNKNOWN;
	}

	/** 규칙 7. 원문 그대로 두되 자리표시 값은 비운다. */
	private static String sentence(String text) {
		if (text == null) {
			return null;
		}
		String stripped = text.strip();
		if (PLACEHOLDER_NONE.equals(stripped) || PLACEHOLDER_UNKNOWN.equals(stripped)) {
			return null;
		}
		return stripped;
	}

	/** 앞뒤 공백 제거 + 연속 공백 하나로. 빈 값은 null. */
	private static String clean(String text) {
		if (text == null) {
			return null;
		}
		String cleaned = text.strip().replaceAll("\\s+", " ");
		return cleaned.isEmpty() ? null : cleaned;
	}

	private record Candidate(ImportedPlace place) {

		LocalDate verifiedOn() {
			return place.evidence().verifiedOn();
		}

	}

}
