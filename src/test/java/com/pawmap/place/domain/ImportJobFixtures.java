package com.pawmap.place.domain;

import java.time.Instant;
import java.util.function.Function;
import java.util.stream.Stream;

import org.junit.jupiter.params.provider.Arguments;

/**
 * 가져오기 실행이 끝날 수 있는 모든 모양과, 그 작업이 사라진 근거 제거의 기준({@link PlaceImportJob#isRemovalReference()})이
 * 되는지. 설계 문서 "제거" 절의 표와 같다. 도메인 단위 테스트와 저장소 쿼리 통합 테스트가 같은 표를 써서 두 조건이 어긋나지
 * 않는지 확인한다.
 */
public final class ImportJobFixtures {

	private ImportJobFixtures() {
	}

	/**
	 * @return (이름, 끝낼 시각을 받아 작업을 만드는 함수, 제거 기준인지)
	 */
	public static Stream<Arguments> removalReferenceCases() {
		return Stream.of(
				// 기준이 되는 작업: DB 의 출처 레코드 집합이 받은 원본과 같아졌다
				Arguments.of("정상 완료: 사라진 레코드를 모두 지움", succeeded(new ImportCounts(4, 4, 0, 0, 4, 1, 1, 0, 0), false),
						true),
				Arguments.of("정상 완료: 사라진 레코드 없음", succeeded(new ImportCounts(4, 4, 0, 0, 4, 0, 0, 0, 0), false), true),
				Arguments.of("정상 완료: 첫 적재", succeeded(new ImportCounts(4, 4, 4, 0, 0, 0, 0, 0, 0), false), true),
				// 기준이 되지 않는 작업
				Arguments.of("값 검증 실패로 제거 건너뜀", succeeded(new ImportCounts(5, 4, 0, 0, 4, 0, 0, 1, 0), true), false),
				Arguments.of("첫 적재에 값이 깨진 행", succeeded(new ImportCounts(5, 4, 4, 0, 0, 0, 0, 1, 0), false), false),
				Arguments.of("행 반영 실패로 제거 건너뜀", succeeded(new ImportCounts(4, 4, 0, 0, 3, 0, 0, 0, 1), true), false),
				Arguments.of("첫 적재에 행 반영 실패", succeeded(new ImportCounts(4, 4, 3, 0, 0, 0, 0, 0, 1), false), false),
				Arguments.of("사라진 레코드 제거가 모두 실패", succeeded(new ImportCounts(4, 4, 0, 0, 4, 0, 0, 0, 4), false), false),
				Arguments.of("사라진 레코드 제거가 일부 실패", succeeded(new ImportCounts(4, 4, 0, 0, 4, 2, 1, 0, 1), false), false),
				Arguments.of("절반 안전장치로 제거 건너뜀", succeeded(new ImportCounts(2, 2, 0, 0, 2, 0, 0, 0, 0), true), false),
				Arguments.of("다른 인스턴스가 먼저 적재해 0건으로 끝낸 첫 기동", succeeded(ImportCounts.zero(), false), false),
				Arguments.of("실패·중단(조회 실패, 오래된 작업 정리, 서버 종료, 다른 경로에 밀림)", failed(), false),
				Arguments.of("아직 RUNNING", running(), false));
	}

	private static Function<Instant, PlaceImportJob> succeeded(ImportCounts counts, boolean removalSkipped) {
		return finishedAt -> {
			PlaceImportJob job = started(finishedAt);
			job.succeed(counts, removalSkipped, finishedAt);
			return job;
		};
	}

	private static Function<Instant, PlaceImportJob> failed() {
		return finishedAt -> {
			PlaceImportJob job = started(finishedAt);
			job.fail("중단됨", finishedAt);
			return job;
		};
	}

	private static Function<Instant, PlaceImportJob> running() {
		return ImportJobFixtures::started;
	}

	private static PlaceImportJob started(Instant finishedAt) {
		return PlaceImportJob.start(PetDataSource.KCISA, ImportTrigger.SCHEDULED, finishedAt.minusSeconds(60));
	}

}
