package com.pawmap.place.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 가져오기 작업의 처리 건수. 모두 0 이상이다.
 *
 * @param rawRows 원본에서 읽은 행 수
 * @param fetched 이번 목록에서 확인된 유효 레코드 수 (상세를 새로 받지 않은 레코드 포함)
 * @param registered 새로 등록한 장소 수
 * @param merged 기존 장소에 근거로 합친 수
 * @param updated 기존 근거를 갱신한 수
 * @param evidenceRemoved 원본에서 사라져 제거한 근거 수
 * @param placesRetired 근거가 모두 사라져 은퇴시킨 장소 수
 * @param invalid 검증에 실패해 건너뛴 행 수
 * @param failed 처리 중 실패한 레코드 수
 */
@Embeddable
public record ImportCounts(@Column(name = "raw_rows", nullable = false) int rawRows,
		@Column(name = "fetched", nullable = false) int fetched,
		@Column(name = "registered", nullable = false) int registered,
		@Column(name = "merged", nullable = false) int merged,
		@Column(name = "updated", nullable = false) int updated,
		@Column(name = "evidence_removed", nullable = false) int evidenceRemoved,
		@Column(name = "places_retired", nullable = false) int placesRetired,
		@Column(name = "invalid", nullable = false) int invalid,
		@Column(name = "failed", nullable = false) int failed) {

	public ImportCounts {
		if (rawRows < 0 || fetched < 0 || registered < 0 || merged < 0 || updated < 0 || evidenceRemoved < 0
				|| placesRetired < 0 || invalid < 0 || failed < 0) {
			throw new IllegalArgumentException("건수는 음수일 수 없습니다");
		}
	}

	public static ImportCounts zero() {
		return new ImportCounts(0, 0, 0, 0, 0, 0, 0, 0, 0);
	}

}
