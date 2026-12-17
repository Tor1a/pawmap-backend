package com.pawmap.place.domain;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.pawmap.place.domain.SizeAllowance.CONDITIONAL;
import static com.pawmap.place.domain.SizeAllowance.LARGE_OK;
import static com.pawmap.place.domain.SizeAllowance.UNKNOWN;
import static com.pawmap.place.domain.SizeAllowance.UP_TO_MEDIUM;
import static com.pawmap.place.domain.SizeAllowance.UP_TO_SMALL;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 크기 분류 규칙. 표는 데이터팀 규칙 초안(60_data-associate_size_fee_rules.md) 1-5절 원문 52종과 1-3절 conditions 17곳이다.
 */
class SizeAllowanceRuleTest {

	private static SizeAllowance classify(String sizeLimit, String conditions) {
		return SizeAllowanceRule.classify(Optional.ofNullable(sizeLimit), Optional.ofNullable(conditions));
	}

	// 1-5절 원문 (conditions 없음). 대소문자 변형 포함
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			모두 가능                         | LARGE_OK
			소형/중형                         | UP_TO_MEDIUM
			소형                              | UP_TO_SMALL
			10kg 미만                         | UP_TO_SMALL
			10kg 이하                         | UP_TO_SMALL
			15kg 이하                         | UP_TO_MEDIUM
			5kg 이하                          | UP_TO_SMALL
			5kg 미만                          | UP_TO_SMALL
			15kg 미만                         | UP_TO_MEDIUM
			8kg 이하                          | UP_TO_SMALL
			8kg 미만                          | UP_TO_SMALL
			12kg 이하                         | UP_TO_MEDIUM
			12kg 미만                         | UP_TO_MEDIUM
			7kg 미만                          | UP_TO_SMALL
			7kg 이하                          | UP_TO_SMALL
			13kg 이하                         | UP_TO_MEDIUM
			13kg 미만                         | UP_TO_MEDIUM
			9kg 이하                          | UP_TO_SMALL
			9kg 미만                          | UP_TO_SMALL
			20kg 이하                         | UP_TO_MEDIUM
			20kg 미만                         | UP_TO_MEDIUM
			16kg 이하                         | UP_TO_MEDIUM
			16kg 미만                         | UP_TO_MEDIUM
			18kg 미만                         | UP_TO_MEDIUM
			17kg 이하 가능                    | UP_TO_MEDIUM
			25kg 미만                         | UP_TO_MEDIUM
			6~18kg                            | UP_TO_SMALL
			6kg 이하                          | UP_TO_SMALL
			6kg 미만                          | UP_TO_SMALL
			4kg 미만                          | UP_TO_SMALL
			3kg 미만                          | UP_TO_SMALL
			3kg 이하 소형                     | UP_TO_SMALL
			5KG 이하                          | UP_TO_SMALL
			5KG 미만                          | UP_TO_SMALL
			10KG 미만                         | UP_TO_SMALL
			10Kg 이하                         | UP_TO_SMALL
			10Kg 미만                         | UP_TO_SMALL
			10kg 이내                         | UP_TO_SMALL
			'10kg, 체고 40cm 이하'            | UP_TO_SMALL
			12kg 이하 소형                    | UP_TO_SMALL
			'소형, 고양이'                    | UP_TO_SMALL
			30kg 미만                         | CONDITIONAL
			35kg 미만                         | CONDITIONAL
			45kg 이하                         | CONDITIONAL
			25~30kg                           | CONDITIONAL
			13~25kg                           | CONDITIONAL
			중형/대형                         | CONDITIONAL
			소형/대형                         | CONDITIONAL
			15kg 이상                         | CONDITIONAL
			'주말, 공휴일 15kg 이하'          | CONDITIONAL
			주말 및 공휴일은 13kg 이하        | CONDITIONAL
			'12kg 이하, 금요일은 모두 가능'   | CONDITIONAL
			""")
	void 원문_52종을_분류한다(String sizeLimit, SizeAllowance expected) {
		assertThat(classify(sizeLimit, null)).isEqualTo(expected);
	}

	@ParameterizedTest(name = "[{index}] {0}kg {1} → {2}")
	@CsvSource({ "10, 이하, UP_TO_SMALL", "11, 이하, UP_TO_MEDIUM", "24, 이하, UP_TO_MEDIUM", "25, 이하, CONDITIONAL",
			"10, 미만, UP_TO_SMALL", "11, 미만, UP_TO_MEDIUM", "25, 미만, UP_TO_MEDIUM", "26, 미만, CONDITIONAL" })
	void 체중_경계값(int kg, String suffix, SizeAllowance expected) {
		assertThat(classify(kg + "kg " + suffix, null)).isEqualTo(expected);
	}

	@Test
	void 크기_원문이_없으면_확인_안_됨이다() {
		assertThat(classify(null, null)).isEqualTo(UNKNOWN);
		assertThat(classify(null, "대형견 입장 불가")).isEqualTo(UNKNOWN);
	}

	@Test
	void 규칙_밖_원문은_확인_안_됨이다() {
		assertThat(classify("문의 바람", null)).isEqualTo(UNKNOWN);
	}

	// 1-3절: "모두 가능"에 붙은 conditions 17곳 (실측 원문과 같은 꼴)
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			대형견 입장 불가                                                     | UP_TO_MEDIUM
			대형견 외부 공간만 가능                                              | CONDITIONAL
			'목줄 착용, 대형견 입마개 필수'                                      | CONDITIONAL
			'야외만 반려동물 동반 가능, 대형견은 목줄, 입마개'                   | CONDITIONAL
			'중, 대형견은 독채 이용'                                             | CONDITIONAL
			'맹견류, 초소형견 입장 불가, 대형견은 목요일과 마지막 주말에만 입장 가능' | CONDITIONAL
			'객실당 최대 소형 4마리 또는 중대형 2마리, 초대형견 입실 불가'      | CONDITIONAL
			'실내운동장은 15kg 미만 전용, 야외 운동장은 모두 가능'              | CONDITIONAL
			""")
	void 모두_가능이어도_conditions에_큰_개_제한이_있으면_낮춘다(String conditions, SizeAllowance expected) {
		assertThat(classify("모두 가능", conditions)).isEqualTo(expected);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			객실당 최대 3마리
			'소, 중, 대형견 공간분리'
			목줄 착용 시 대형견도 입장 가능
			""")
	void 제한이_아닌_conditions는_대형_가능을_유지한다(String conditions) {
		assertThat(classify("모두 가능", conditions)).isEqualTo(LARGE_OK);
	}

	@Test
	void conditions_검사는_모두_가능에만_건다() {
		assertThat(classify("10kg 미만", "대형견 입장 불가")).isEqualTo(UP_TO_SMALL);
		assertThat(classify("대형견", "대형견 입마개 필수")).isEqualTo(LARGE_OK);
	}

	// KTO 규칙 보정(대표 결정 2026-12-15, 규칙 v2 1-1절): 대형견을 빼거나 막는 문장이 있으면 대형 가능·조건 있음을 중형까지로
	@ParameterizedTest(name = "[{index}] {0} / {1} → {2}")
	@CsvSource(delimiter = '|', nullValues = "NULL", textBlock = """
			맹견 및 대형견 제외 동반 가능                                       | '목줄 착용 / 배변봉투 지참 및 배변처리 필수' | UP_TO_MEDIUM
			맹견 및 대형견 제외 동반 가능                                       | NULL                                         | UP_TO_MEDIUM
			대형견 제외 전 견종 동반 가능                                       | NULL                                         | UP_TO_MEDIUM
			중형/대형                                                           | 대형견 입장 금지                             | UP_TO_MEDIUM
			30kg 미만                                                           | 대형견은 안 됨                               | UP_TO_MEDIUM
			중형/대형                                                           | 대형견은 입장이 안됩니다                     | UP_TO_MEDIUM
			중형/대형                                                           | 대형견 출입 제한                             | UP_TO_MEDIUM
			중형/대형                                                           | 대형 반려동물 동반 불가                      | UP_TO_MEDIUM
			'주말, 공휴일 15kg 이하'                                            | 대형견 입장 불가                             | UP_TO_MEDIUM
			'15kg 미만 중소형견만 입장 가능(맹견 및 대형견 입장 불가)'          | NULL                                         | UP_TO_MEDIUM
			'대형견 제외 15kg 미만의 중, 소형견 입장 가능케이지나 반려견 유모차 이용' | NULL                                 | UP_TO_MEDIUM
			대형견                                                              | 대형견 제한 없음                             | LARGE_OK
			대형견                                                              | 초대형견 입장 불가                           | LARGE_OK
			대형견                                                              | '대형견 입마개 필수, 주방 출입 불가'         | LARGE_OK
			대형견                                                              | 중·소형견 불가                               | LARGE_OK
			'소형견~중형견(15kg 이하) 가능, 대형견(15kg 이상)은 사전 문의 필수* 맹견, 털이 많이 빠지는견은 불가' | NULL | CONDITIONAL
			""")
	void 대형견을_빼거나_막는_문장이_있으면_중형까지로_낮춘다(String sizeLimit, String conditions, SizeAllowance expected) {
		assertThat(classify(sizeLimit, conditions)).isEqualTo(expected);
	}

	// 규칙 v2 3절 권고 1: 구역마다 대형견 허용·불가가 섞이면 낮추지 않고 조건 있음 (2770 미산분교 캠핑장 실제 원문)
	@Test
	void 구역별로_대형견_전용과_불가가_섞이면_조건_있음이다() {
		assertThat(classify("[사이트 별 동반 가능 반려견]- 1~9번 : 중·소형견 사이트- 10~16번 : 대형견 전용 사이트 (중·소형견 불가)- "
				+ "17~19번(몽골천막에 4면 가림막 사이트) : 중·소형견 전용- 20~25번 : 중·소형견 사이트 (대형견 불가)"
				+ "*마사토 사이트와 블럭 사이트는 소형견만 가능합니다.", null))
			.isEqualTo(CONDITIONAL);
	}

	// 규칙 v2 3절 권고 4: 계절 한정은 조건 있음 (3271)
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			'- 대형견은 여름에만 동반 가능합니다.(야외테이블 이용 가능 계절, 보호자의 각별한 주의를 요청드립니다.)'
			대형견은 하절기 한정
			""")
	void 계절_한정이면_조건_있음이다(String sizeLimit) {
		assertThat(classify(sizeLimit, null)).isEqualTo(CONDITIONAL);
	}

	// 규칙 v2 3절 권고 5: 나이·접종 "이상"은 지우고 판정한다. kg 이상만 조건 있음
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			'맹견 제외 체중 12kg 미만, 체고 40cm 미만, 4개월령 이상 10세 미만의 동물등록을 마친 전 견종 동반 가능' | UP_TO_MEDIUM
			맹견 제외 예방접종 완료한 3개월 이상의 전 견종 동반 가능                                               | UNKNOWN
			맹견 제외 생후 6개월 이상 반려동물등록 및 종합예방접종이 완료된 전 견종 동반 가능                        | UNKNOWN
			'예방접종 4차 이상 필수, 10kg 이하'                                                                      | UP_TO_SMALL
			'1살 이상, 소형'                                                                                         | UP_TO_SMALL
			15kg 이상                                                                                                | CONDITIONAL
			15kg이상 입마개                                                                                          | CONDITIONAL
			""")
	void 나이_접종_이상은_크기_판정에_쓰지_않는다(String sizeLimit, SizeAllowance expected) {
		assertThat(classify(sizeLimit, null)).isEqualTo(expected);
	}

	// 규칙 v2 3절 권고 6: 중소형 계열은 중형까지. kg 가 같이 있으면 더 좁은 쪽
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			중소형견 동반 가능              | UP_TO_MEDIUM
			중·소형견 가능                  | UP_TO_MEDIUM
			'중, 소형견 입장 가능'          | UP_TO_MEDIUM
			소·중형견                       | UP_TO_MEDIUM
			'중소형견, 8kg 이하'            | UP_TO_SMALL
			'15kg 미만 중소형견만'          | UP_TO_MEDIUM
			""")
	void 중소형_계열은_중형까지다(String sizeLimit, SizeAllowance expected) {
		assertThat(classify(sizeLimit, null)).isEqualTo(expected);
	}

	// 규칙 v2 3절 권고 7: ㎏·㎝ 한 글자 단위 (2636)
	@Test
	void 한_글자_단위_kg도_읽는다() {
		assertThat(classify("20㎏ 미만 동반 가능", null)).isEqualTo(UP_TO_MEDIUM);
		assertThat(classify("5㎏ 이하, 체고 30㎝", null)).isEqualTo(UP_TO_SMALL);
	}

	// be-manager 재검토 낮음 2~4 회귀 행: 소형 전용 문장이 조건 있음·중형까지로 넓어지지 않는다
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			'10kg 미만 소형견 (여름 성수기 제외)'          | UP_TO_SMALL
			'소형견만 가능, 동절기 휴장'                   | UP_TO_SMALL
			'10kg 미만 소형견만, 대형견 사이트 이용 불가'  | UP_TO_SMALL
			객실 중 소형견 전용 객실만 가능                | UP_TO_SMALL
			'중 · 소형견 가능'                             | UP_TO_MEDIUM
			""")
	void 소형_전용_문장은_계절_구역_단어로_넓어지지_않는다(String sizeLimit, SizeAllowance expected) {
		assertThat(classify(sizeLimit, null)).isEqualTo(expected);
	}

	// Codex #1: 원문의 너무 큰 kg 수는 예외 없이 확인 안 됨 (예외가 나면 그 장소가 든 목록 조회 전체가 실패한다)
	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource(delimiter = '|', textBlock = """
			9999999999kg 이하
			99999999999999999999kg 미만
			'소형, 2147483648kg 이하'
			""")
	void 표현할_수_없는_큰_kg_수는_확인_안_됨이다(String sizeLimit) {
		assertThat(classify(sizeLimit, null)).isEqualTo(UNKNOWN);
	}

	// 팀장 결정 2026-12-17(R1~R4, 60_data-lead_s1_decision.md 5-4절): kg 숫자로는 대형 가능이 나오지 않는다. 하한 있는 범위는 상한만으로
	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			25Kg 이하 동반 가능                          | CONDITIONAL
			100kg 이하                                   | CONDITIONAL
			30㎏ 미만                                    | CONDITIONAL
			25~30 kg                                     | CONDITIONAL
			10~30kg                                      | CONDITIONAL
			20kg~30kg                                    | CONDITIONAL
			20-30kg                                      | CONDITIONAL
			6-18kg                                       | UP_TO_SMALL
			13~25kg 미만                                 | UP_TO_SMALL
			6~24kg                                       | UP_TO_SMALL
			10~25kg 미만                                 | UP_TO_SMALL
			3~5kg                                        | UP_TO_SMALL
			5~10kg                                       | UP_TO_SMALL
			10~15kg 소형                                 | UP_TO_SMALL
			10~30kg 중소형견                             | UP_TO_MEDIUM
			10~30kg 소형견만                             | UP_TO_SMALL
			20kg~30kg 소형                               | UP_TO_SMALL
			'5kg 이하 (10~30kg 사전 문의)'               | UP_TO_SMALL
			소형/중형/대형                               | LARGE_OK
			30kg 이하 소형                               | UP_TO_SMALL
			30kg 미만 중소형견                           | UP_TO_MEDIUM
			주말 30kg 이하                               | CONDITIONAL
			30kg 이상                                    | CONDITIONAL
			9999999999~99999999999kg                     | UNKNOWN
			9999999999~20kg                              | UNKNOWN
			20kg~9999999999kg                            | UNKNOWN
			30~20kg                                      | UP_TO_MEDIUM
			6～18kg                                      | UP_TO_SMALL
			6∼18kg                                       | UP_TO_SMALL
			6–18kg                                       | UP_TO_SMALL
			17kg 이하 또는 6개월 미만 대형견 동반 가능   | UP_TO_MEDIUM
			""")
	void kg_숫자로는_대형_가능이_나오지_않는다(String sizeLimit, SizeAllowance expected) {
		assertThat(classify(sizeLimit, null)).isEqualTo(expected);
	}

	// 같은 결정 5-4절: 조건 있음으로 바뀐 kg 원문에도 대형견 제외 보정은 그대로 건다
	@Test
	void kg_조건_있음에도_대형견_제외_보정을_건다() {
		assertThat(classify("45kg 이하", "대형견 입장 불가")).isEqualTo(UP_TO_MEDIUM);
	}

}
