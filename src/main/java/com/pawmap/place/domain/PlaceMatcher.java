package com.pawmap.place.domain;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 서로 다른 출처의 두 장소가 같은 장소인지 판정하는 도메인 서비스.
 * <p>
 * 정리한 이름(공백·괄호·가운뎃점 같은 기호를 빼고 소문자로 바꾼 이름)의 한쪽이 다른 쪽을 포함하고, 두 좌표가
 * {@value #MAX_DISTANCE_METERS}m 이내면 같은 장소다. 잘못 합치면 다른 장소의 동반 정보가 섞이므로 애매하면 합치지
 * 않는다: 정리한 이름 중 짧은 쪽이 {@value #MIN_CONTAINED_NAME_LENGTH}자보다 짧으면(예: '숲') 다른 장소로 본다.
 */
public final class PlaceMatcher {

	static final double MAX_DISTANCE_METERS = 100;

	static final int MIN_CONTAINED_NAME_LENGTH = 2;

	/**
	 * 후보 반경에 더하는 여유 비율. 판정은 구면(하버사인, 평균 반지름) 거리로 하지만 후보 조회(PostGIS geography)는 WGS84
	 * 타원체 거리로 잰다. 짧은 거리에서 두 모델의 차이는 위치·방향에 따라 최대 약 0.56%다(타원체 곡률 반지름 약 6,335~6,400km
	 * 대 평균 반지름 6,371km). 예: (37.0, 127.0)–(37.0, 127.001125)는 구면 약 99.90m, 타원체 약 100.14m. 1% 여유를 두면
	 * 구면으로 100m 이내인 장소는 모두 후보에 든다.
	 */
	static final double CANDIDATE_MARGIN_RATIO = 1.01;

	/**
	 * 같은 장소 후보를 찾는 반경. 판정 거리({@link #MAX_DISTANCE_METERS})에 거리 모델 차이 여유({@link #CANDIDATE_MARGIN_RATIO})를
	 * 더해 올림한다. 후보가 조금 더 넓어도 판정은 {@link #isSamePlace} 가 구면 100m 로 한다.
	 */
	private static final SearchRadius CANDIDATE_RADIUS = new SearchRadius(
			(int) Math.ceil(MAX_DISTANCE_METERS * CANDIDATE_MARGIN_RATIO));

	/**
	 * 문자(한글·영문 등)와 숫자만 남긴다. 공백, 괄호, 가운뎃점(·•), 하이픈 등 기호는 모두 지운다. 한글 가운뎃점으로 흔히 쓰는
	 * 'ㆍ'(U+318D, 아래아)는 유니코드상 문자라서 따로 지운다. NFKC 가 이를 U+119E 로 바꾸므로 둘 다 지운다.
	 */
	private static final Pattern REMOVED = Pattern.compile("[^\\p{L}\\p{N}]|[\\u119E\\u318D]");

	/**
	 * 후보 중 같은 장소를 찾는다. 이미 같은 출처의 근거가 있는 후보는 이름이 같아도 건너뛴다: 같은 출처 안의 서로 다른
	 * 레코드는 다른 장소다 (예: 남이섬 ↔ 남이섬노래박물관).
	 * @param source 들어오는 레코드의 출처
	 * @param nearestFirst 가까운 순으로 정렬한 후보
	 * @return 맞는 후보 중 가장 가까운 ACTIVE 장소, 없으면 가장 가까운 은퇴한 장소
	 */
	public Optional<Place> findSamePlace(PlaceName name, Location location, PetDataSource source,
			List<Place> nearestFirst) {
		return findSamePlace(name, location, source, Set.of(), Set.of(), nearestFirst);
	}

	/**
	 * 후보 중 같은 장소를 찾는다.
	 * <p>
	 * ACTIVE 후보: 같은 출처의 근거가 있으면 건너뛰되, 그 근거가 모두 {@code retiring} 에 있으면 건너뛰지 않는다. 이름·주소가
	 * 바뀌어 원본에서 사라진 옛 레코드의 장소는 이번 가져오기가 끝나면 이 출처의 근거가 남지 않으므로, 새 레코드를 그 장소에
	 * 합쳐 장소를 이어 간다. 사라지지 않는 같은 출처 근거가 하나라도 있으면 다른 장소다 (예: 남이섬 ↔ 남이섬노래박물관).
	 * <p>
	 * 은퇴한 후보: 남은 근거는 원본에 이미 없는 "곧 없어질 근거"로 보아 같은 출처라도 합칠 수 있다. 단, 같은 출처의 남은 근거
	 * 레코드가 이번 실행에서 받은 레코드({@code seenRecordIds})에 있으면 그 레코드가 원래 장소를 되살려야 하므로 건너뛴다.
	 * 그래야 같은 실행에서 이름이 비슷한 이웃 레코드가 먼저 와도 은퇴한 장소를 가로채지 못한다.
	 * @param source 들어오는 레코드의 출처
	 * @param retiring 이번 가져오기에서 제거될 이 출처의 레코드. 제거하지 않을 때는 비어 있다
	 * @param seenRecordIds 이번 실행에서 원본으로부터 받은 이 출처의 레코드 ID
	 * @param nearestFirst 가까운 순으로 정렬한 후보 (은퇴한 장소 포함)
	 * @return 맞는 후보 중 가장 가까운 ACTIVE 장소, 없으면 가장 가까운 은퇴한 장소
	 */
	public Optional<Place> findSamePlace(PlaceName name, Location location, PetDataSource source,
			Set<SourceRecordId> retiring, Set<String> seenRecordIds, List<Place> nearestFirst) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(retiring, "retiring");
		Objects.requireNonNull(seenRecordIds, "seenRecordIds");
		// 보이는(ACTIVE) 장소를 먼저 찾고, 없을 때만 은퇴한 장소를 되살린다. 더 가까운 은퇴 장소가 먼저 잡히면
		// 이미 지도에 있는 장소와 중복된 장소가 되살아나기 때문이다.
		List<Place> matches = nearestFirst.stream()
			.filter(candidate -> isEligible(candidate, source, retiring, seenRecordIds))
			.filter(candidate -> isSamePlace(name, location, candidate.name(), candidate.location()))
			.toList();
		return matches.stream()
			.filter(candidate -> !candidate.isRetired())
			.findFirst()
			.or(() -> matches.stream().findFirst());
	}

	private static boolean isEligible(Place candidate, PetDataSource source, Set<SourceRecordId> retiring,
			Set<String> seenRecordIds) {
		if (candidate.isHidden()) {
			return false;
		}
		if (candidate.isRetired()) {
			return candidate.petPolicies()
				.stream()
				.noneMatch(p -> p.source() == source && seenRecordIds.contains(p.sourceRecordId().value()));
		}
		return !candidate.hasEvidenceFromExcept(source, retiring);
	}

	/**
	 * 회원 제보와 같은 장소를 찾는다. 출처 규칙 없이 같은 이름·100m 만 본다: 같은 곳을 두 번째 회원이 제보하면 이미
	 * USER 근거가 있는 장소에 연결해야 하기 때문이다. 숨긴 장소는 후보가 아니다.
	 * @param nearestFirst 가까운 순으로 정렬한 후보 (은퇴한 장소 포함)
	 * @return 맞는 후보 중 가장 가까운 ACTIVE 장소, 없으면 가장 가까운 은퇴한 장소
	 */
	public Optional<Place> findSubmissionMatch(PlaceName name, Location location, List<Place> nearestFirst) {
		List<Place> matches = nearestFirst.stream()
			.filter(candidate -> !candidate.isHidden())
			.filter(candidate -> isSamePlace(name, location, candidate.name(), candidate.location()))
			.toList();
		return matches.stream()
			.filter(Place::isActive)
			.findFirst()
			.or(() -> matches.stream().findFirst());
	}

	/**
	 * 같은 장소 후보를 찾을 반경. 이 반경 안의 장소를 가까운 순으로 {@link #findSamePlace} 에 넘긴다.
	 */
	public SearchRadius candidateRadius() {
		return CANDIDATE_RADIUS;
	}

	public boolean isSamePlace(PlaceName name, Location location, PlaceName otherName, Location otherLocation) {
		return namesOverlap(name.value(), otherName.value())
				&& location.distanceMetersTo(otherLocation) <= MAX_DISTANCE_METERS;
	}

	/**
	 * 정리한 두 이름의 한쪽이 다른 쪽을 포함하는지. 짧은 쪽이 {@value #MIN_CONTAINED_NAME_LENGTH}자보다 짧으면 겹치지 않는
	 * 것으로 본다. 카카오 장소 연결은 별도 규칙({@link KakaoPlaceMatcher})을 쓴다.
	 */
	static boolean namesOverlap(String name, String otherName) {
		String a = normalize(name);
		String b = normalize(otherName);
		boolean aIsShorter = a.length() <= b.length();
		String shorter = aIsShorter ? a : b;
		String longer = aIsShorter ? b : a;
		if (shorter.codePointCount(0, shorter.length()) < MIN_CONTAINED_NAME_LENGTH) {
			return false;
		}
		return longer.contains(shorter);
	}

	/**
	 * 비교용으로 이름을 정리한다. 전각 문자는 NFKC 로 반각으로 바꾼다.
	 */
	static String normalize(String name) {
		String nfkc = Normalizer.normalize(name, Normalizer.Form.NFKC);
		return REMOVED.matcher(nfkc).replaceAll("").toLowerCase(Locale.ROOT);
	}

}
