package com.pawmap.place.domain;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 근거 하나의 요금 원문(extraFee)과 조건 원문(conditions)·크기 원문(sizeLimit)으로 {@link ExtraFeeStatus} 를 정하는 규칙.
 * <p>
 * 규칙의 원본은 데이터팀 규칙(60_data-associate_size_fee_rules.md 3절, v2 1-2절·3절 권고 2~3)이다. 위에서부터 처음 맞는 것을
 * 쓴다.
 * <ol>
 * <li>값 없음 → 조건·크기 원문에 요금 문구가 있으면 있음, 아니면 확인 안 됨</li>
 * <li>정확히 "없음" → 조건·크기 원문에 요금 문구가 있으면 있음, 아니면 없음 ("추가 요금 없음" 필터에 요금이 있는 곳이 보이지
 * 않도록 좁은 쪽)</li>
 * <li>정확히 "변동" → 있음</li>
 * <li>숫자나 "원"이 있음(금액, 범위, 크기별·견당 금액) → 있음</li>
 * <li>그 밖 → 조건·크기 원문에 요금 문구가 있으면 있음, 아니면 확인 안 됨</li>
 * </ol>
 * 요금 문구는 문장 조각(" / ", "- ", ". ", 줄바꿈으로 자름)마다 본다. 금액(N원, N만원, N천원)이나 요금 단어(입장료·이용료·요금·
 * 추가금·추가 비용·비용 발생·청구·부과·부가되다·견당·마리당·유료·보증금·예치금·지불 등)가 있으면 요금 문구다. 다만 반려동물 단어 없이 "포함"이 있는 조각(예: "전기 이용료는 사이트 요금에 포함")과,
 * 금액 앞에 사람 요금 표현(1인·인원 초과·성인 등)이 있고 반려동물 단어가 없는 조각은 세지 않는다.
 * <p>
 * 알려진 한계: 요금 단어 뒤의 "무료"·"없음"(예: "입장료 무료")은 읽지 않아 있음으로 판정한다. 좁은 쪽이라 반목표는 아니다.
 */
public final class ExtraFeeRule {

	private static final Pattern FRAGMENT_SEPARATOR = Pattern.compile(" / |- |\\. |\\n");

	private static final Pattern AMOUNT = Pattern.compile("\\d[\\d,.]*\\s?(만\\s?)?원|\\d+\\s?천\\s?원");

	private static final Pattern FEE_WORD = Pattern.compile("입장료|이용료|사용료|대여료|요금|추가금|추가 ?비용|비용 ?발생|비용이 청구|청구|부과|부가(되|됩|합|함|해|하)"
			+ "|견당|마리당|유료|보증금|예치금|지불");

	private static final Pattern PERSON_FEE = Pattern.compile("1인|인원 초과|성인|어린이|입장객");

	private static final Pattern PET_WORD = Pattern.compile("반려|강아지|고양이|견|마리|동물");

	private static final int PERSON_FEE_LOOKBEHIND = 12;

	private static final Pattern AMOUNT_IN_FEE = Pattern.compile("[0-9]|원");

	private ExtraFeeRule() {
	}

	public static ExtraFeeStatus classify(Optional<String> extraFee, Optional<String> conditions,
			Optional<String> sizeLimit) {
		boolean feeInText = Stream.of(conditions, sizeLimit)
			.flatMap(Optional::stream)
			.flatMap(FRAGMENT_SEPARATOR::splitAsStream)
			.anyMatch(ExtraFeeRule::mentionsPetFee);
		if (extraFee.isEmpty()) {
			return feeInText ? ExtraFeeStatus.CHARGED : ExtraFeeStatus.UNKNOWN;
		}
		String fee = extraFee.get().strip();
		if (fee.equals("없음")) {
			return feeInText ? ExtraFeeStatus.CHARGED : ExtraFeeStatus.NONE;
		}
		if (fee.equals("변동") || AMOUNT_IN_FEE.matcher(fee).find() || feeInText) {
			return ExtraFeeStatus.CHARGED;
		}
		return ExtraFeeStatus.UNKNOWN;
	}

	private static boolean mentionsPetFee(String fragment) {
		if (fragment.contains("포함") && !PET_WORD.matcher(fragment).find()) {
			return false;
		}
		boolean mentionsFee = AMOUNT.matcher(fragment).find() || FEE_WORD.matcher(fragment).find();
		return mentionsFee && !isPersonFee(fragment);
	}

	/**
	 * 금액 앞 12글자 안에 사람 요금 표현이 있고 조각에 반려동물 단어가 없으면 사람 요금이다.
	 */
	private static boolean isPersonFee(String fragment) {
		if (PET_WORD.matcher(fragment).find()) {
			return false;
		}
		Matcher amount = AMOUNT.matcher(fragment);
		while (amount.find()) {
			String before = fragment.substring(Math.max(0, amount.start() - PERSON_FEE_LOOKBEHIND), amount.start());
			if (PERSON_FEE.matcher(before).find()) {
				return true;
			}
		}
		return false;
	}

}
