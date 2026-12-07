package com.pawmap.place.domain;

import java.util.OptionalInt;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SourceRemovalPolicyTest {

	private final SourceRemovalPolicy policy = new SourceRemovalPolicy();

	@Test
	void 받은_수가_기준_건수의_절반_이상이면_제거한다() {
		assertThat(policy.allowsRemoval(2, 4, 4, 0)).isTrue();
		assertThat(policy.allowsRemoval(4, 4, 4, 0)).isTrue();
		assertThat(policy.allowsRemoval(2, 3, 3, 0)).isTrue();
		assertThat(policy.allowsRemoval(10, 4, 4, 0)).isTrue();
	}

	@Test
	void 받은_수가_기준_건수의_절반보다_적으면_제거하지_않는다() {
		assertThat(policy.allowsRemoval(1, 4, 4, 0)).isFalse();
		assertThat(policy.allowsRemoval(1, 3, 3, 0)).isFalse();
		assertThat(policy.allowsRemoval(0, 1, 1, 0)).isFalse();
	}

	@Test
	void 절반_비교는_기준_집합_크기가_아니라_기준_건수로_한다() {
		// 제거를 건너뛴 실행이 남긴 레코드로 DB 가 5건이 됐어도, 마지막 정상 완료 건수 4의 절반 이상이면 제거한다
		assertThat(policy.allowsRemoval(2, 5, 4, 0)).isTrue();
		assertThat(policy.allowsRemoval(2, 4, 5, 0)).isFalse();
	}

	@Test
	void 기준_집합이_비어_있으면_제거할_것이_없다() {
		assertThat(policy.allowsRemoval(0, 0, 0, 0)).isFalse();
		assertThat(policy.allowsRemoval(5, 0, 0, 0)).isFalse();
		assertThat(policy.allowsRemoval(5, 0, 4, 0)).isFalse();
	}

	@Test
	void 기준_건수가_0이면_제거하지_않는다() {
		assertThat(policy.allowsRemoval(5, 4, 0, 0)).isFalse();
	}

	@Test
	void 값이_깨진_행이_하나라도_있으면_제거하지_않는다() {
		assertThat(policy.allowsRemoval(4, 4, 4, 0)).isTrue();
		assertThat(policy.allowsRemoval(4, 4, 4, 1)).isFalse();
		assertThat(policy.allowsRemoval(10, 4, 4, 3)).isFalse();
	}

	@Test
	void 반영에_실패한_행이_하나라도_있으면_반영_뒤에_제거하지_않는다() {
		assertThat(policy.allowsRemovalAfterSync(4, 4, 4, 0, 0)).isTrue();
		assertThat(policy.allowsRemovalAfterSync(4, 4, 4, 0, 1)).isFalse();
		assertThat(policy.allowsRemovalAfterSync(10, 4, 4, 0, 3)).isFalse();
	}

	@Test
	void 반영_뒤에도_원본_조건을_함께_본다() {
		assertThat(policy.allowsRemovalAfterSync(1, 4, 4, 0, 0)).isFalse();
		assertThat(policy.allowsRemovalAfterSync(4, 4, 4, 1, 0)).isFalse();
		assertThat(policy.allowsRemovalAfterSync(5, 0, 0, 0, 0)).isFalse();
		assertThat(policy.allowsRemovalAfterSync(2, 5, 4, 0, 0)).isTrue();
	}

	@Test
	void 기준_건수는_마지막_정상_완료_작업의_건수다() {
		assertThat(policy.referenceCount(5, OptionalInt.of(4))).isEqualTo(4);
		assertThat(policy.referenceCount(2, OptionalInt.of(4))).isEqualTo(4);
	}

	@Test
	void 정상_완료_작업이_없거나_건수가_0이면_기준_집합_크기를_쓴다() {
		assertThat(policy.referenceCount(5, OptionalInt.empty())).isEqualTo(5);
		assertThat(policy.referenceCount(5, OptionalInt.of(0))).isEqualTo(5);
		assertThat(policy.referenceCount(0, OptionalInt.empty())).isZero();
	}

	@Test
	void 음수_건수는_받지_않는다() {
		assertThatThrownBy(() -> policy.allowsRemoval(-1, 4, 4, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.allowsRemoval(4, -1, 4, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.allowsRemoval(4, 4, -1, 0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.allowsRemoval(4, 4, 4, -1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.allowsRemovalAfterSync(4, 4, 4, 0, -1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.referenceCount(-1, OptionalInt.empty()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> policy.referenceCount(4, OptionalInt.of(-1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 제거_대상은_기준에_있고_이번에_받지_못한_레코드다() {
		assertThat(policy.removalTargets(Set.of("a", "b", "c"), Set.of("a", "x")))
			.containsExactlyInAnyOrder(new SourceRecordId("b"), new SourceRecordId("c"));
		assertThat(policy.removalTargets(Set.of("a"), Set.of("a"))).isEmpty();
	}

}
