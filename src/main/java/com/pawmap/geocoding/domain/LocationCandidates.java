package com.pawmap.geocoding.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 동네 후보와 장소 후보를 하나의 목록으로 합치는 규칙.
 */
public final class LocationCandidates {

	public static final int MAX = 10;

	private LocationCandidates() {
	}

	/** 가게·병원·대형마트·상가·이벤트 등 뺄 업종으로 구분된 후보를 뺀다. 순서는 유지하고, 다 빠지면 빈 목록이다. */
	public static List<LocationCandidate> excludeStores(List<LocationCandidate> candidates) {
		return candidates.stream().filter(c -> !c.placeKind().excludedFromCandidates()).toList();
	}

	/**
	 * 동네 후보를 앞에, 장소 후보를 뒤에 두고, 이름과 소수 4자리 좌표가 같은 후보는 먼저 나온 것만 남긴 뒤 limit개로 자른다.
	 */
	public static List<LocationCandidate> merge(List<LocationCandidate> regions, List<LocationCandidate> places,
			int limit) {
		List<LocationCandidate> merged = new ArrayList<>();
		Set<DuplicateKey> seen = new HashSet<>();
		for (List<LocationCandidate> source : List.of(regions, places)) {
			for (LocationCandidate candidate : source) {
				if (merged.size() >= limit) {
					return merged;
				}
				if (seen.add(DuplicateKey.of(candidate))) {
					merged.add(candidate);
				}
			}
		}
		return merged;
	}

	private record DuplicateKey(String name, long lat, long lng) {

		static DuplicateKey of(LocationCandidate candidate) {
			Coordinates c = candidate.coordinates();
			return new DuplicateKey(candidate.name(), Math.round(c.lat() * 10_000), Math.round(c.lng() * 10_000));
		}

	}

}
