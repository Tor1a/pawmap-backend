package com.pawmap.place.domain;

import java.text.Normalizer;
import java.util.Locale;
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
	 * 문자(한글·영문 등)와 숫자만 남긴다. 공백, 괄호, 가운뎃점(·•), 하이픈 등 기호는 모두 지운다. 한글 가운뎃점으로 흔히 쓰는
	 * 'ㆍ'(U+318D, 아래아)는 유니코드상 문자라서 따로 지운다. NFKC 가 이를 U+119E 로 바꾸므로 둘 다 지운다.
	 */
	private static final Pattern REMOVED = Pattern.compile("[^\\p{L}\\p{N}]|[\\u119E\\u318D]");

	public boolean isSamePlace(PlaceName name, Location location, PlaceName otherName, Location otherLocation) {
		return namesOverlap(name, otherName) && location.distanceMetersTo(otherLocation) <= MAX_DISTANCE_METERS;
	}

	private static boolean namesOverlap(PlaceName name, PlaceName otherName) {
		String a = normalize(name.value());
		String b = normalize(otherName.value());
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
