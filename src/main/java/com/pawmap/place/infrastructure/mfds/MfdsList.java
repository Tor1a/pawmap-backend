package com.pawmap.place.infrastructure.mfds;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 반려동물 동반 음식점 엑셀 한 번의 결과. baseDate는 파일명에서 읽은 기준일(없으면 empty). */
public record MfdsList(List<MfdsListRow> rows, Optional<LocalDate> baseDate) {
}
