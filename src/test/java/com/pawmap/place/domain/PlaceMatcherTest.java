package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceMatcherTest {

	private final PlaceMatcher matcher = new PlaceMatcher();

	private static final Location HERE = new Location(37.5665, 126.9780);

	/** 북쪽으로 약 m 미터 떨어진 곳 (위도 1도 ≈ 111,195m, 평균 반지름 구 기준) */
	private static Location north(double meters) {
		return new Location(HERE.lat() + meters / 111_195.08, HERE.lng());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "서울숲|서울숲", "서울숲|서울 숲", "서울숲 공원|서울숲(공원)", "국립중앙박물관|국립 중앙 박물관 (용산)",
			"한국ㆍ현대 미술관|한국·현대미술관", "Pet Cafe|pet-cafe", "ＡＢＣ카페|abc 카페", "멍멍카페|멍멍카페 시청점", "덕수궁|덕수궁 돌담길" })
	void 정리한_이름의_한쪽이_다른_쪽을_포함하고_100m_이내면_같은_장소(String name, String otherName) {
		assertThat(matcher.isSamePlace(new PlaceName(name), HERE, new PlaceName(otherName), north(50))).isTrue();
		assertThat(matcher.isSamePlace(new PlaceName(otherName), north(50), new PlaceName(name), HERE)).isTrue();
	}

	@Test
	void 거리는_100m까지_포함하고_넘으면_다른_장소() {
		PlaceName name = new PlaceName("서울숲");

		assertThat(matcher.isSamePlace(name, HERE, name, north(99.9))).isTrue();
		assertThat(matcher.isSamePlace(name, HERE, name, north(100.5))).isFalse();
	}

	@Test
	void 이름이_서로_포함되지_않으면_가까워도_다른_장소() {
		assertThat(matcher.isSamePlace(new PlaceName("멍멍카페"), HERE, new PlaceName("냥냥카페"), HERE)).isFalse();
	}

	@Test
	void 정리한_이름의_짧은_쪽이_2자보다_짧으면_합치지_않는다() {
		assertThat(matcher.isSamePlace(new PlaceName("숲"), HERE, new PlaceName("서울숲"), HERE)).isFalse();
		assertThat(matcher.isSamePlace(new PlaceName("(A)"), HERE, new PlaceName("A카페"), HERE)).isFalse();
		assertThat(matcher.isSamePlace(new PlaceName("카페"), HERE, new PlaceName("멍멍카페"), HERE)).isTrue();
	}

	@Test
	void 기호만_있는_이름은_정리하면_비므로_어떤_장소와도_합치지_않는다() {
		assertThat(matcher.isSamePlace(new PlaceName("( · )"), HERE, new PlaceName("( · )"), HERE)).isFalse();
	}

	@Test
	void 이름_정리는_공백_괄호_가운뎃점을_지우고_소문자로_바꾼다() {
		assertThat(PlaceMatcher.normalize(" 서울 숲 (Seoul·Forest)ㆍ[A] ")).isEqualTo("서울숲seoulforesta");
	}

	@Test
	void 같은_출처의_근거가_있는_후보는_이름이_같아도_합치지_않는다() {
		Place sameSource = place("남이섬", HERE, PetDataSource.KCISA);

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA, List.of(sameSource)))
			.isEmpty();
	}

	@Test
	void 같은_출처의_근거가_모두_제거될_레코드면_합친다() {
		Place renamed = place("남이섬", HERE, PetDataSource.KCISA);
		SourceRecordId oldRecord = renamed.petPolicies().get(0).sourceRecordId();

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA, Set.of(oldRecord),
				Set.of(), List.of(renamed)))
			.containsSame(renamed);
	}

	@Test
	void 제거되지_않을_같은_출처_근거가_하나라도_있으면_합치지_않는다() {
		SourceRecordId retiring = new SourceRecordId("남이섬|old");
		Place mixed = Place.register(new PlaceName("남이섬"), PlaceCategory.TOURIST_SPOT, null, HERE, false,
				List.of(evidence(PetDataSource.KCISA, retiring), evidence(PetDataSource.KCISA,
						new SourceRecordId("남이섬노래박물관|addr"))));
		Place other = place("남이섬노래박물관", HERE, PetDataSource.KCISA);

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA, Set.of(retiring),
				Set.of(), List.of(mixed, other)))
			.isEmpty();
	}

	@Test
	void 주어진_순서에서_처음_맞는_후보를_고른다() {
		Place sameSourceFirst = place("남이섬", HERE, PetDataSource.KCISA);
		Place notMatching = place("냥냥카페", HERE, PetDataSource.KTO);
		Place first = place("남이섬", north(10), PetDataSource.KTO);
		Place second = place("남이섬 선착장", north(20), PetDataSource.KTO);

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA,
				List.of(sameSourceFirst, notMatching, first, second)))
			.containsSame(first);
		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA, List.of(second, first)))
			.containsSame(second);
	}

	@Test
	void 후보_반경은_판정_거리에_거리_모델_차이_여유를_더한다() {
		// 구면(판정)과 WGS84 타원체(후보 조회) 거리 차이는 최대 약 0.56%라 1% 여유를 둔다
		assertThat(matcher.candidateRadius()).isEqualTo(new SearchRadius(101));
		assertThat((double) matcher.candidateRadius().meters())
			.isGreaterThanOrEqualTo(PlaceMatcher.MAX_DISTANCE_METERS * 1.0056);
	}

	@Test
	void 후보_반경_안이어도_같은_장소_판정은_구면_100m로_한다() {
		Location boundary = new Location(37.0, 127.001125);
		Location justOutside = new Location(37.0, 127.00113);
		Location origin = new Location(37.0, 127.0);
		assertThat(origin.distanceMetersTo(boundary)).isLessThanOrEqualTo(PlaceMatcher.MAX_DISTANCE_METERS);
		assertThat(origin.distanceMetersTo(justOutside)).isGreaterThan(PlaceMatcher.MAX_DISTANCE_METERS)
			.isLessThan(matcher.candidateRadius().meters());

		assertThat(matcher.isSamePlace(new PlaceName("남이섬"), origin, new PlaceName("남이섬"), boundary)).isTrue();
		assertThat(matcher.isSamePlace(new PlaceName("남이섬"), origin, new PlaceName("남이섬"), justOutside)).isFalse();
	}

	@Test
	void 맞는_후보가_없으면_비어_있다() {
		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA,
				List.of(place("냥냥카페", HERE, PetDataSource.KTO), place("남이섬", north(500), PetDataSource.KTO))))
			.isEmpty();
		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), HERE, PetDataSource.KCISA, List.of())).isEmpty();
	}

	@Test
	void retiredCandidateWithLeftoverFromSameSourceIsEligible() {
		Place retired = retired("남이섬", PetDataSource.KCISA, "옛|주소");

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), north(50), PetDataSource.KCISA, Set.of(), Set.of(),
				List.of(retired)))
			.containsSame(retired);
	}

	@Test
	void retiredCandidateWhoseLeftoverWasSeenIsSkipped() {
		Place retired = retired("남이섬", PetDataSource.KCISA, "옛|주소");

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), north(50), PetDataSource.KCISA, Set.of(),
				Set.of("옛|주소"), List.of(retired)))
			.isEmpty();
	}

	@Test
	void retiredCandidateWithOtherSourceLeftoverIsEligible() {
		Place retired = retired("남이섬", PetDataSource.KTO, "옛|주소");

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), north(50), PetDataSource.KCISA, Set.of(),
				Set.of("옛|주소"), List.of(retired)))
			.containsSame(retired);
	}

	@Test
	void retiredCandidateStillNeedsSameNameWithin100m() {
		Place retired = retired("남이섬", PetDataSource.KCISA, "옛|주소");

		assertThat(matcher.findSamePlace(new PlaceName("냥냥카페"), north(50), PetDataSource.KCISA, Set.of(), Set.of(),
				List.of(retired)))
			.isEmpty();
		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), north(150), PetDataSource.KCISA, Set.of(), Set.of(),
				List.of(retired)))
			.isEmpty();
	}

	@Test
	void activeCandidateWinsOverNearerRetiredCandidate() {
		Place retired = retired("남이섬", PetDataSource.KCISA, "옛|주소");
		Place active = place("남이섬", north(80), PetDataSource.KTO);

		assertThat(matcher.findSamePlace(new PlaceName("남이섬"), north(10), PetDataSource.KCISA, Set.of(), Set.of(),
				List.of(retired, active)))
			.containsSame(active);
	}

	private static Place retired(String name, PetDataSource source, String recordId) {
		Place place = Place.register(new PlaceName(name), PlaceCategory.TOURIST_SPOT, null, HERE, false,
				List.of(evidence(source, new SourceRecordId(recordId))));
		place.retire();
		return place;
	}

	private static PetPolicyEvidence evidence(PetDataSource source, SourceRecordId recordId) {
		return PetPolicyEvidence.of(source, recordId, Set.of(PetType.DOG), AccompanyScope.ALL_AREAS, null, null, null,
				LocalDate.of(2024, 1, 1));
	}

	private static Place place(String name, Location location, PetDataSource source) {
		return Place.register(new PlaceName(name), PlaceCategory.TOURIST_SPOT, null, location, false,
				List.of(PetPolicyEvidence.of(source, new SourceRecordId(name + location), Set.of(PetType.DOG),
						AccompanyScope.ALL_AREAS, null, null, null, LocalDate.of(2024, 1, 1))));
	}

	@Test
	void submissionMatchesPlaceWithSameSource() {
		Place submitted = userPlace("멍멍카페", north(30));

		assertThat(matcher.findSubmissionMatch(new PlaceName("멍멍카페"), HERE, List.of(submitted))).containsSame(submitted);
	}

	@Test
	void submissionMatchesSpacingVariant() {
		Place submitted = userPlace("멍멍 카페", north(50));

		assertThat(matcher.findSubmissionMatch(new PlaceName("멍멍카페"), HERE, List.of(submitted))).containsSame(submitted);
	}

	@Test
	void submissionPrefersActiveOverNearerRetired() {
		Place retired = place("남이섬", north(10), PetDataSource.KCISA);
		retired.retire();
		Place active = place("남이섬", north(80), PetDataSource.KTO);

		assertThat(matcher.findSubmissionMatch(new PlaceName("남이섬"), HERE, List.of(retired, active))).containsSame(active);
	}

	@Test
	void submissionRevivesRetiredWhenNoActive() {
		Place retired = place("남이섬", north(10), PetDataSource.KCISA);
		retired.retire();

		assertThat(matcher.findSubmissionMatch(new PlaceName("남이섬"), HERE, List.of(retired))).containsSame(retired);
	}

	@Test
	void submissionSkipsHidden() {
		Place hidden = userPlace("멍멍카페", north(10));
		hidden.hide();

		assertThat(matcher.findSubmissionMatch(new PlaceName("멍멍카페"), HERE, List.of(hidden))).isEmpty();
	}

	@Test
	void submissionIgnoresDifferentNameOrFarPlace() {
		assertThat(matcher.findSubmissionMatch(new PlaceName("멍멍카페"), HERE,
				List.of(userPlace("냥냥카페", north(10)), userPlace("멍멍카페", north(150)))))
			.isEmpty();
	}

	private static Place userPlace(String name, Location location) {
		return place(name, location, PetDataSource.USER);
	}

}
