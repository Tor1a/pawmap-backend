package com.pawmap.place.domain;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.pawmap.place.domain.ExtraFeeStatus.CHARGED;
import static com.pawmap.place.domain.ExtraFeeStatus.NONE;
import static com.pawmap.place.domain.ExtraFeeStatus.UNKNOWN;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 요금 분류 규칙. 데이터팀 규칙 초안 3-1·3-2절. "변동"은 3값으로 줄일 때 CHARGED(기획 Q3).
 */
class ExtraFeeRuleTest {

	private static ExtraFeeStatus classify(String extraFee, String conditions) {
		return classify(extraFee, conditions, null);
	}

	private static ExtraFeeStatus classify(String extraFee, String conditions, String sizeLimit) {
		return ExtraFeeRule.classify(Optional.ofNullable(extraFee), Optional.ofNullable(conditions),
				Optional.ofNullable(sizeLimit));
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			없음                                                   | NONE
			변동                                                   | CHARGED
			'10,000원'                                             | CHARGED
			'5,000~8,000원'                                        | CHARGED
			'7,000~1,0000원'                                       | CHARGED
			'소형견 5,000원, 중형견 6,000원, 대형견 7,000원'       | CHARGED
			'소형견 7,000원, 중대형견 10,000원'                    | CHARGED
			'7kg 미만 6,000원, 7kg 이상 7,000원'                   | CHARGED
			'9kg 이하 6,000~8,000원, 14kg 이하 8,000~10,000원'     | CHARGED
			'3마리부터 견당 3,000원'                               | CHARGED
			'1마리당 5,000원'                                      | CHARGED
			""")
	void 요금_원문을_분류한다(String extraFee, ExtraFeeStatus expected) {
		assertThat(classify(extraFee, null)).isEqualTo(expected);
	}

	@Test
	void 요금_원문이_없으면_확인_안_됨이다() {
		assertThat(classify(null, null)).isEqualTo(UNKNOWN);
	}

	@Test
	void 규칙_밖_원문은_확인_안_됨이다() {
		assertThat(classify("문의", null)).isEqualTo(UNKNOWN);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			'목줄, 입마개, 환경예치금 50,000원'
			보증금 별도
			예치금 있음
			'1박 10,000원 추가'
			""")
	void 없음이어도_conditions에_금액_보증금_예치금이_있으면_있음이다(String conditions) {
		assertThat(classify("없음", conditions)).isEqualTo(CHARGED);
	}

	@Test
	void 없음에_금액이_아닌_conditions는_없음을_유지한다() {
		assertThat(classify("없음", "목줄 착용, 대형견 입마개 필수")).isEqualTo(NONE);
		assertThat(classify("없음", "15kg 미만 전용")).isEqualTo(NONE);
	}

	// KTO 규칙 보정(대표 결정 2026-12-15): 조건에 입장료·이용료·요금·금액이 있으면 요금 원문이 없거나 "없음"이어도 있음
	@ParameterizedTest(name = "[{index}] {0} / {1}")
	@CsvSource(delimiter = '|', nullValues = "NULL", textBlock = """
			NULL | '자유이용,목줄 착용 / 강아지 입장료 5,000원사람은 1인 1음료 주문'
			NULL | '토, 일 반려견 입장 가능- 반려견 입장료 있음(매주 수요일 반려견 무료 입장)'
			NULL | 반려견 마리당 3만원 추가요금
			NULL | 매장 이용객에 한하여 산책은 입장료 지불 후 가능
			NULL | 반려견 이용료 별도
			없음 | 강아지 입장료 5,000원
			""")
	void 조건에_입장료_이용료_요금_금액이_있으면_있음이다(String extraFee, String conditions) {
		assertThat(classify(extraFee, conditions)).isEqualTo(CHARGED);
	}

	@Test
	void 요금_원문이_없고_조건에도_요금_문구가_없으면_확인_안_됨이다() {
		assertThat(classify(null, "목줄 착용 / 배변봉투 지참")).isEqualTo(UNKNOWN);
	}

	// 규칙 v2 3절 권고 3: 요금 단어 확장 (3178, 3038, 2802, 만원)
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			'목줄 착용 / - 금, 토, 국가공휴일엔 동반 불가- 캠핑장 내 산책 금지- 1견당 1만원 추가금 발생- 배변봉투 지참'
			'목줄 착용 / - 외부 세면장 이용 시 비용 발생 - 내부 세면장은 동반 불가'
			'반려동물에 의한 침구류 세탁이 필요한 경우 세탁 비용이 청구 될 수 있습니다.'
			반려견 1마리 5 만원
			반려견 동반 시 추가 비용 있음
			반려견 동반 유료
			'반려동물 동행 시 5 만원의 보증금(퇴실 때 문제 없으면 반환)을 받고 있습니다.'
			""")
	void 넓힌_요금_단어가_조건에_있으면_있음이다(String conditions) {
		assertThat(classify(null, conditions)).isEqualTo(CHARGED);
	}

	// 규칙 v2 3절 권고 3: 크기 칸에 적힌 요금도 본다 (3152)
	@Test
	void 크기_원문에_적힌_요금도_있음이다() {
		assertThat(classify(null, null, "10kg이하  1마리까지 가능. 단 1마리당  2만원 추가비용.")).isEqualTo(CHARGED);
		assertThat(classify("없음", null, "10kg이하  1마리까지 가능. 단 1마리당  2만원 추가비용.")).isEqualTo(CHARGED);
	}

	// 규칙 v2 3절 권고 2: "포함" 조각과 사람 요금은 반려동물 요금이 아니다 (2822 실제 원문 일부)
	@Test
	void 포함이나_사람_요금_조각은_요금으로_세지_않는다() {
		String conditions = "소형견 2마리, 대형견 1마리까지 무료입니다. 매너 타임은 밤 11시 이후부터 오전 8시까지 입니다. "
				+ "전기 이용료는 사이트 요금에 포함되어있습니다. 전기 단자가 설치되어 있으나 릴선 및 멀티탭은 꼭 가져오셔야 됩니다. "
				+ "사이트 별 기준 이용 인원 초과 시 1인 당 10,000원입니다.(현장 결제)";
		assertThat(classify(null, conditions)).isEqualTo(UNKNOWN);
		assertThat(classify("없음", conditions)).isEqualTo(NONE);
	}

	// "여부가"의 "부가"는 요금이 아니다 (2496, 3334 실제 원문)
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			'목줄 착용 / - 정원 혼잡도에 따라 동반 여부가 상이할 수 있어 방문 전 사전 문의 필수- 카페 내부는 동반 불가'
			'이동장(켄넬)사용 / - 마트와 식당은 출입 불가- 매장별 출입 가능 여부가 상이하므로 개별 문의 필요'
			""")
	void 여부가는_요금_문구가_아니다(String conditions) {
		assertThat(classify(null, conditions)).isEqualTo(UNKNOWN);
	}

	@Test
	void 부가는_동사로_쓰일_때만_요금이다() {
		assertThat(classify(null, "퇴실 점검 중 문제 발생 시 청소비가 부가됩니다")).isEqualTo(CHARGED);
	}

	@Test
	void 사람_요금과_반려동물_요금이_한_조각에_있으면_있음이다() {
		assertThat(classify(null, "성인 1인 10,000원, 반려견 5,000원")).isEqualTo(CHARGED);
	}

	// 알려진 한계(be-manager 지적): 요금 단어 뒤의 "무료"·"없음"을 읽지 않아 있음으로 판정한다. 좁은 쪽이라 반목표는 아니다
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			반려견 입장료 무료
			추가 요금 없음
			""")
	void 알려진_한계_요금_단어_뒤의_무료_없음은_읽지_않는다(String conditions) {
		assertThat(classify("없음", conditions)).isEqualTo(CHARGED);
	}

	// be-manager 재검토 낮음 1 회귀 행: 반려동물 요금이 적힌 조각은 "포함"이 있어도 요금이다
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			'반려견 1마리당 1만원 (부가세 포함)'
			'반려견 동반 시 1박 2만원 추가, 조식 포함'
			'고양이 5,000원 (부가세 포함)'
			""")
	void 반려동물_요금_조각은_포함이_있어도_있음이다(String conditions) {
		assertThat(classify("없음", conditions)).isEqualTo(CHARGED);
	}

}
