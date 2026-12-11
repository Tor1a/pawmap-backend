package com.pawmap.place.infrastructure.mfds;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
 * 식약처 목록 행과 I1200 업소를 연결해 가져올 장소로 바꾸는 순수 규칙. 상태가 없다.
 */
final class MfdsPlaceConverter {

	private static final Map<String, PlaceCategory> CATEGORIES = Map.of("일반음식점", PlaceCategory.RESTAURANT,
			"휴게음식점", PlaceCategory.CAFE, "제과점영업", PlaceCategory.CAFE);

	/** 대한민국 범위. Location은 지구 전체 범위만 검사하므로 여기서 따로 거른다. */
	private static final double MIN_LAT = 33.0;

	private static final double MAX_LAT = 38.7;

	private static final double MIN_LNG = 124.5;

	private static final double MAX_LNG = 132.0;

	private MfdsPlaceConverter() {
	}

	/** 목록 행 검사 결과. */
	sealed interface RowCheck permits Candidate, Excluded, Invalid {
	}

	/** I1200 조회 대상. */
	record Candidate(String recordId, PlaceCategory category, MfdsListRow row) implements RowCheck {
	}

	/** 대상 업종이 아니라 건너뛴 정상 행. */
	record Excluded() implements RowCheck {
	}

	/** 필수 값이 없거나 ID·이름·주소가 너무 긴 행. */
	record Invalid() implements RowCheck {
	}

	static RowCheck check(MfdsListRow row) {
		String name = collapse(row.name());
		String industry = collapse(row.industry());
		String address = collapse(row.address());
		if (name.isEmpty() || industry.isEmpty() || address.isEmpty()) {
			return new Invalid();
		}
		PlaceCategory category = CATEGORIES.get(industry);
		if (category == null) {
			return new Excluded();
		}
		String recordId = name + "|" + address;
		if (recordId.length() > SourceRecordId.MAX_LENGTH || row.name().strip().length() > PlaceName.MAX_LENGTH
				|| row.address().strip().length() > Address.MAX_LENGTH) {
			return new Invalid();
		}
		return new Candidate(recordId, category, row);
	}

	/** 첫 {@code (} 또는 {@code ,} 앞까지만 남기고 모든 공백을 지운다. */
	static String normalizeAddress(String address) {
		if (address == null) {
			return "";
		}
		int cut = address.length();
		for (int i = 0; i < address.length(); i++) {
			char ch = address.charAt(i);
			if (ch == '(' || ch == ',') {
				cut = i;
				break;
			}
		}
		return address.substring(0, cut).replaceAll("\\s+", "");
	}

	/** 영업 중이고 반려동물 동반(Y)이며 주소가 맞는 업소가 정확히 한 건이고 그 좌표가 국내 범위일 때만 돌려준다. */
	static Optional<MfdsBusiness> match(MfdsListRow row, List<MfdsBusiness> found) {
		String wanted = normalizeAddress(row.address());
		if (wanted.isEmpty()) {
			return Optional.empty();
		}
		List<MfdsBusiness> matches = found.stream()
			.filter(b -> "Y".equals(trim(b.petOutinYn())))
			.filter(b -> trim(b.closedOn()).isEmpty())
			.filter(b -> wanted.equals(normalizeAddress(b.address())))
			.toList();
		if (matches.size() != 1) {
			return Optional.empty();
		}
		return hasKoreanCoordinates(matches.get(0)) ? Optional.of(matches.get(0)) : Optional.empty();
	}

	static ImportedPlace toPlace(Candidate c, MfdsBusiness b, LocalDate listBaseDate, LocalDate today) {
		MfdsListRow row = c.row();
		Location location = new Location(Double.parseDouble(trim(b.siteY())), Double.parseDouble(trim(b.siteX())));
		PetPolicyEvidence evidence = PetPolicyEvidence.of(PetDataSource.MFDS, new SourceRecordId(c.recordId()),
				EnumSet.of(PetType.DOG, PetType.CAT), AccompanyScope.UNKNOWN, null, null, null,
				verifiedOn(b.lastUpdated(), listBaseDate, today));
		return new ImportedPlace(new PlaceName(row.name().strip()), c.category(), new Address(row.address().strip()),
				location, false, evidence);
	}

	private static LocalDate verifiedOn(String lastUpdated, LocalDate listBaseDate, LocalDate today) {
		String text = trim(lastUpdated);
		if (text.length() >= 10) {
			try {
				return LocalDate.parse(text.substring(0, 10));
			}
			catch (DateTimeParseException e) {
				// 읽지 못하면 목록 기준일로 넘어간다
			}
		}
		return listBaseDate != null ? listBaseDate : today;
	}

	private static boolean hasKoreanCoordinates(MfdsBusiness b) {
		try {
			double lat = Double.parseDouble(trim(b.siteY()));
			double lng = Double.parseDouble(trim(b.siteX()));
			return lat >= MIN_LAT && lat <= MAX_LAT && lng >= MIN_LNG && lng <= MAX_LNG;
		}
		catch (NumberFormatException e) {
			return false;
		}
	}

	/** strip + 연속 공백 1칸. null은 빈 문자열. */
	private static String collapse(String text) {
		return trim(text).replaceAll("\\s+", " ");
	}

	private static String trim(String text) {
		return text == null ? "" : text.strip();
	}

}
