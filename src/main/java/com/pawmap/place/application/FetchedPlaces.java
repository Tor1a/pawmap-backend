package com.pawmap.place.application;

import java.util.List;
import java.util.Set;

/**
 * 출처에서 한 번 가져온 결과.
 * @param seenRecordIds 포함 조건을 통과한 모든 행의 원본 레코드 ID (값 검증에 실패한 행 포함)
 * @param rawRows 원본 행 수
 * @param excluded 조건에 맞지 않거나 중복이라 쓰지 않은 행 수
 * @param invalid 값 검증에 실패해 건너뛴 행 수
 */
public record FetchedPlaces(List<ImportedPlace> places, Set<String> seenRecordIds, int rawRows, int excluded,
		int invalid) {
}
