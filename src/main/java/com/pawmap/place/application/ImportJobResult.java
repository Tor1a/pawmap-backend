package com.pawmap.place.application;

import java.time.Instant;

import com.pawmap.place.domain.ImportCounts;
import com.pawmap.place.domain.PlaceImportJob;

/**
 * 가져오기 작업 기록.
 * @param source {@code KTO} 또는 {@code KCISA}
 * @param status {@code RUNNING}, {@code SUCCEEDED}, {@code FAILED}
 * @param removalSkipped 안전장치 때문에 사라진 근거 제거를 건너뛰었는지
 * @param failureReason 실패하지 않았으면 {@code null}
 */
public record ImportJobResult(long id, String source, String status, Instant startedAt, ImportCounts counts,
		boolean removalSkipped, String failureReason) {

	static ImportJobResult from(PlaceImportJob job) {
		return new ImportJobResult(job.id().orElseThrow(), job.source().name(), job.status().name(), job.startedAt(),
				job.counts(),
				job.removalSkipped(), job.failureReason().orElse(null));
	}

}
