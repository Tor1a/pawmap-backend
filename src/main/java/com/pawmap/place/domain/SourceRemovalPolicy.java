package com.pawmap.place.domain;

import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 원본에서 사라진 출처 레코드의 근거를 제거할지 정하는 규칙.
 * <p>
 * 이번에 받은 레코드 수가 기준 건수의 절반보다 적으면 원본이 비정상이라고 보고 제거하지 않는다. 원본 장애로 장소가 한꺼번에
 * 지워지는 것을 막는 안전장치다. 기준 건수({@link #referenceCount})는 그 출처의 마지막 "정상 완료" 작업
 * ({@link PlaceImportJob#isRemovalReference()}: 성공했고, 제거를 건너뛰지 않았고, 가져온 레코드가 있고, 반영·제거 실패와 값이
 * 깨진 행이 없는 작업)이 가져온 레코드 수다. 그런 작업이 없으면 가져오기 전 DB 에 있던 그 출처의 레코드 수(기준 집합 크기)를
 * 쓴다.
 * <ul>
 * <li>DB 의 기준 집합 크기를 그대로 쓰지 않는 이유: 반영에 실패해 제거를 건너뛴 실행은 새 레코드만 더하고 옛 레코드를 남기므로
 * DB 의 레코드 수가 원본보다 커진다. 그 수를 기준으로 삼으면 다음 실행부터 같은 원본이 계속 절반 미만이 되어 제거가 영원히
 * 막힌다.</li>
 * <li>제거를 건너뛴 실행은 기준이 되지 않으므로, 몇 행만 돌려주는 고장 난 원본은 기준을 끌어내리지 못하고 계속 안전장치에
 * 걸린다.</li>
 * </ul>
 * <p>
 * 값 검증에 실패한 행이 하나라도 있으면 제거를 통째로 건너뛴다. 이름·주소가 바뀐 레코드의 새 행이 검증에 실패하면 옛 근거만
 * 지워지고 새 행은 등록되지 않아 장소가 사라지기 때문이다.
 * <p>
 * 제거는 행 반영을 마친 뒤에 하고, 반영에 실패한 행이 하나라도 있어도 건너뛴다({@link #allowsRemovalAfterSync}). 이름·주소가
 * 바뀐 레코드의 새 행 반영이 실패하면, 옛 근거만 지워져 장소가 사라지기 때문이다.
 * <p>
 * 제거 대상은 기준 건수와 관계없이 DB 의 기준 집합에서 이번에 받지 못한 레코드다({@link #removalTargets}).
 */
public final class SourceRemovalPolicy {

	/**
	 * 절반 안전장치가 비교할 기준 건수.
	 * @param baselineCount 가져오기 전 DB 에 있던 그 출처의 레코드 수
	 * @param lastCompletedCount 그 출처의 마지막 정상 완료 작업이 가져온 레코드 수. 없으면 비어 있다
	 * @return 마지막 정상 완료 작업의 건수. 없거나 0이면 {@code baselineCount}. 0을 기준으로 삼으면 어떤 원본이든 절반
	 * 이상이 되어 안전장치가 꺼지므로 쓰지 않는다
	 */
	public int referenceCount(int baselineCount, OptionalInt lastCompletedCount) {
		requireNonNegative(baselineCount);
		if (lastCompletedCount.isPresent()) {
			requireNonNegative(lastCompletedCount.getAsInt());
			if (lastCompletedCount.getAsInt() > 0) {
				return lastCompletedCount.getAsInt();
			}
		}
		return baselineCount;
	}

	/**
	 * 받은 원본만 보고 제거해도 되는지. 행 반영 전에 이번에 제거될 레코드를 정할 때 쓴다. 실제 제거 여부는
	 * {@link #allowsRemovalAfterSync} 로 정한다.
	 * @param seenCount 이번에 원본에서 받은 레코드 수
	 * @param baselineCount 가져오기 전 DB 에 있던 그 출처의 레코드 수
	 * @param referenceCount 절반 안전장치의 기준 건수 ({@link #referenceCount})
	 * @param invalidCount 값 검증에 실패해 건너뛴 행 수
	 * @return 제거를 진행해도 되는지. 기준 집합이 비어 있으면(첫 적재) 제거할 것이 없고, 값이 깨진 행이 있거나 기준 건수가
	 * 0이면 안전하지 않으므로 {@code false}
	 */
	public boolean allowsRemoval(int seenCount, int baselineCount, int referenceCount, int invalidCount) {
		requireNonNegative(seenCount);
		requireNonNegative(baselineCount);
		requireNonNegative(referenceCount);
		requireNonNegative(invalidCount);
		return invalidCount == 0 && baselineCount > 0 && referenceCount > 0
				&& (long) seenCount * 2 >= referenceCount;
	}

	/**
	 * 행 반영을 마친 뒤 실제로 제거해도 되는지. {@link #allowsRemoval} 조건에 더해 반영에 실패한 행이 없어야 한다.
	 * @param failedCount 반영에 실패한 행 수
	 */
	public boolean allowsRemovalAfterSync(int seenCount, int baselineCount, int referenceCount, int invalidCount,
			int failedCount) {
		requireNonNegative(failedCount);
		return allowsRemoval(seenCount, baselineCount, referenceCount, invalidCount) && failedCount == 0;
	}

	/**
	 * 기준 집합에 있었지만 이번에 받지 못한 레코드.
	 */
	public Set<SourceRecordId> removalTargets(Set<String> baseline, Set<String> seen) {
		return baseline.stream()
			.filter(id -> !seen.contains(id))
			.map(SourceRecordId::new)
			.collect(Collectors.toUnmodifiableSet());
	}

	private static void requireNonNegative(int count) {
		if (count < 0) {
			throw new IllegalArgumentException("레코드 수는 음수일 수 없습니다");
		}
	}

}
