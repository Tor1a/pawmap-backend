package com.pawmap.place.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 근거 하나의 크기 원문(sizeLimit)과 조건 원문(conditions)으로 {@link SizeAllowance} 를 정하는 규칙.
 * <p>
 * 규칙의 원본은 데이터팀 규칙(60_data-associate_size_fee_rules.md 1절, v2 1절·3절 권고 1~7)이다. 원문은 "받아 줄 수 있는 가장
 * 큰 개"를 말한다고 읽고, 애매하면 더 좁은 쪽을 따른다. 판정 전에 소문자로 바꾸고 ㎏·㎝를 kg·cm 로 바꾸며, 크기 원문에서
 * 나이·접종 횟수 표현(예: "4개월령 이상", "4차 이상")을 지운다. 그다음 위에서부터 처음 맞는 것을 쓴다.
 * <ol>
 * <li>값 없음 → 확인 안 됨</li>
 * <li>정확히 "모두 가능" → conditions 검사({@link #ofAllAllowed}), 걸리지 않으면 대형 가능</li>
 * <li>요일·주말·공휴일·평일 → 조건 있음. 계절(여름·겨울·동절기·하절기·시즌·계절)은 원문에 "대형"이 있을 때만 조건 있음(소형 전용
 * 문장이 계절 단어로 대형견 필터에 뜨지 않게)</li>
 * <li>"N kg 이상" → 조건 있음 (하한일 수 있어 뜻이 불분명)</li>
 * <li>"소형/대형"(중형이 빠짐), 또는 "소형/중형/대형"이 아닌 "중형/대형"(소형이 빠짐) → 조건 있음. 받는 크기를 나열한 원문에서 한
 * 크기가 빠진 것이라 크기만으로 가능이라 하지 않는다(팀장 결정 2026-12-17 R4). 아래 대형견 제외 보정은 그대로 건다</li>
 * <li>구역마다 대형견 허용과 불가가 섞임(바로 뒤에 부정어가 없는 "대형견 전용·가능" + "사이트·구역·N번 :" + 대형견 제외 문장) →
 * 조건 있음. 아래 대형견 제외 보정을 하지 않는다</li>
 * <li>N kg (첫 kg 숫자나, 그것을 포함하는 범위의 하한·상한이 9자리를 넘으면 원문 오류로 보고 확인 안 됨, 대표 승인 2026-12-17). kg 숫자로는 대형 가능이 나오지 않는다(팀장 결정 2026-12-17 R1~R3).
 * <ul>
 * <li>하한이 있는 범위("A~B kg", "A kg~B kg", 구분자 ~ ∼ ～ – -): 첫 kg 일치의 숫자 시작 위치가 범위 일치 구간 [start, end) 안에
 * 있고 하한 &lt; 상한일 때만 범위로 보고 상한만으로 판정한다. 상한이 대형 기준(이하 25 이상, 미만 25 초과)이면 조건 있음, 아니면
 * 소형까지(범위 밖 체중에 가능이 나오지 않게 더 좁은 쪽)</li>
 * <li>범위가 아니면 체중 표. 결과가 대형 가능이면 조건 있음으로 바꾼다(상한만 있는 원문은 받는 가장 작은 개를 말하지 않는다)</li>
 * <li>두 경우 모두 크기 단어도 있으면 더 좁은 쪽(중소형 계열은 중형까지, 슬래시 없는 "소형"은 소형까지)</li>
 * </ul>
 * </li>
 * <li>중소형 계열(중소형·소중형, 또는 구분자 ·,/ 로 이은 중·소형·소·중형) → 중형까지. "객실 중 소형견"처럼 공백만 있으면 아니다</li>
 * <li>"대형" → 대형 가능, "중형" → 중형까지, "소형" → 소형까지</li>
 * <li>그 밖 → 확인 안 됨</li>
 * </ol>
 * 결과가 대형 가능이나 조건 있음이어도, 크기 원문이나 조건 원문 한 필드 안에 대형견을 빼거나 막는 문장(대형견 뒤 구분자 없이 8글자
 * 안에 제외·불가·금지·제한·안 됨·안 되·안 됩)이 있으면 중형까지로 낮춘다(대표 결정 2026-12-15). 초대형견만 막는 문장, 중·대형처럼 앞에
 * 다른 크기가 붙은 "대형", "제한 없음"은 걸지 않는다.
 */
public final class SizeAllowanceRule {

	private static final String ALL_ALLOWED = "모두 가능";

	private static final Pattern KG = Pattern.compile("(\\d+)\\s*kg");

	/** 하한이 있는 범위. 1군 하한, 3군 상한. 하한 쪽 kg 는 있어도 없어도 된다 */
	private static final Pattern KG_RANGE = Pattern.compile("(\\d+)\\s*(kg)?\\s*[~∼～–-]\\s*(\\d+)\\s*kg");

	/** int 로 안전하게 읽을 수 있는 kg 자릿수. 넘으면 원문 오류로 보고 확인 안 됨으로 둔다 */
	private static final int MAX_KG_DIGITS = 9;

	private static final Pattern KG_OR_MORE = Pattern.compile("\\d+\\s*kg\\s*이상");

	private static final Pattern AGE_OR_DOSE = Pattern
		.compile("\\d+\\s?(개월령?|주령|세|살|차|회)\\s?(이상|이하|미만|이전|이내|초과)");

	private static final Pattern DAY_DEPENDENT = Pattern.compile("요일|주말|공휴일|평일");

	private static final Pattern SEASON = Pattern.compile("여름|겨울|동절기|하절기|시즌|계절");

	private static final Pattern MEDIUM_AND_SMALL = Pattern.compile("중\\s*[·,/]\\s*소형|소\\s*[·,/]\\s*중형|중소형|소중형");

	private static final Pattern LARGE_DOG_ALLOWED_IN_ZONE = Pattern
		.compile("대형견?\\s?(전용|가능)(?![^,.;/\\n]{0,8}?(제외|불가|금지|제한|안 ?됨|안 ?돼|안 ?되|안 ?됩))");

	private static final Pattern ZONE = Pattern.compile("사이트|구역|번\\s?:");

	private static final Pattern LARGE_DOG_BANNED = Pattern.compile("(^|[^초])대형견 ?입(장|실) ?불가");

	private static final Pattern LARGE_DOG_EXCLUDED = Pattern.compile(
			"(?<!초)(?<![중소][·,/ ]?)대형(견| ?반려동물| ?반려견| ?동물)?[^,.;/\\n]{0,8}?(제외|불가|금지|제한(?! ?없)|안 ?됨|안 ?돼|안 ?되|안 ?됩)");

	private static final Pattern LARGE_DOG_RESTRICTED = Pattern.compile(
			"대형견.{0,8}(입마개|외부 공간만|독채|목요일)|초대형견[^,]*불가|[0-9]+ ?kg (미만|이하) 전용", Pattern.DOTALL);

	private SizeAllowanceRule() {
	}

	public static SizeAllowance classify(Optional<String> sizeLimit, Optional<String> conditions) {
		Optional<String> size = sizeLimit.map(SizeAllowanceRule::normalize)
			.map(s -> AGE_OR_DOSE.matcher(s).replaceAll(" "));
		Optional<String> cond = conditions.map(SizeAllowanceRule::normalize);
		if (size.isPresent() && isZoneMixed(size.get())) {
			return SizeAllowance.CONDITIONAL;
		}
		SizeAllowance base = classifyBySizeText(size, cond.orElse(""));
		boolean mayAdmitLargeDogs = base == SizeAllowance.LARGE_OK || base == SizeAllowance.CONDITIONAL;
		if (mayAdmitLargeDogs && (excludesLargeDogs(size) || excludesLargeDogs(cond))) {
			return SizeAllowance.UP_TO_MEDIUM;
		}
		return base;
	}

	private static boolean isZoneMixed(String size) {
		return LARGE_DOG_ALLOWED_IN_ZONE.matcher(size).find() && ZONE.matcher(size).find()
				&& LARGE_DOG_EXCLUDED.matcher(size).find();
	}

	private static boolean excludesLargeDogs(Optional<String> text) {
		return text.map(t -> LARGE_DOG_EXCLUDED.matcher(t).find()).orElse(false);
	}

	private static SizeAllowance classifyBySizeText(Optional<String> sizeLimit, String conditions) {
		if (sizeLimit.isEmpty()) {
			return SizeAllowance.UNKNOWN;
		}
		String size = sizeLimit.get().strip();
		if (size.equals(ALL_ALLOWED)) {
			return ofAllAllowed(conditions);
		}
		boolean seasonalForLargeDogs = SEASON.matcher(size).find() && size.contains("대형");
		if (DAY_DEPENDENT.matcher(size).find() || seasonalForLargeDogs || KG_OR_MORE.matcher(size).find()
				|| size.contains("소형/대형") || (size.contains("중형/대형") && !size.contains("소형/중형/대형"))) {
			return SizeAllowance.CONDITIONAL;
		}
		Matcher kg = KG.matcher(size);
		if (kg.find()) {
			Optional<MatchResult> range = rangeContaining(size, kg.start(1));
			boolean rangeTooLong = range.map(r -> isTooLong(r.group(1)) || isTooLong(r.group(3))).orElse(false);
			if (isTooLong(kg.group(1)) || rangeTooLong) {
				return SizeAllowance.UNKNOWN;
			}
			SizeAllowance byKg = byKg(size, kg, range);
			return sizeWord(size).map(byKg::narrowerOf).orElse(byKg);
		}
		if (MEDIUM_AND_SMALL.matcher(size).find()) {
			return SizeAllowance.UP_TO_MEDIUM;
		}
		if (size.contains("대형")) {
			return SizeAllowance.LARGE_OK;
		}
		if (size.contains("중형")) {
			return SizeAllowance.UP_TO_MEDIUM;
		}
		if (size.contains("소형")) {
			return SizeAllowance.UP_TO_SMALL;
		}
		return SizeAllowance.UNKNOWN;
	}

	/**
	 * kg 숫자로 정하는 값. 첫 kg 일치를 포함하는 하한 있는 범위가 있으면 상한만으로(대형 기준이면 조건 있음, 아니면 소형까지), 없으면
	 * 체중 표로 정하되 대형 가능은 조건 있음으로 바꾼다.
	 * 하한이 상한보다 작지 않으면 범위로 보지 않고 체중 표로 간다.
	 * @param firstKg 이미 찾은 첫 kg 일치
	 * @param range 첫 kg 일치를 포함하는 범위 일치. 이 메서드에 올 때 첫 kg 와 범위의 숫자는 모두 {@link #MAX_KG_DIGITS} 자리 이하다
	 */
	private static SizeAllowance byKg(String size, Matcher firstKg, Optional<MatchResult> range) {
		boolean exclusive = size.contains("미만");
		if (range.isPresent()) {
			int lo = Integer.parseInt(range.get().group(1));
			int hi = Integer.parseInt(range.get().group(3));
			if (lo < hi) {
				return isLarge(hi, exclusive) ? SizeAllowance.CONDITIONAL : SizeAllowance.UP_TO_SMALL;
			}
		}
		SizeAllowance byWeight = byWeight(Integer.parseInt(firstKg.group(1)), exclusive);
		return byWeight == SizeAllowance.LARGE_OK ? SizeAllowance.CONDITIONAL : byWeight;
	}

	/**
	 * 첫 kg 숫자 시작 위치가 일치 구간 [start, end) 안에 있는 첫 범위 일치. 없으면 비어 있다.
	 */
	private static Optional<MatchResult> rangeContaining(String size, int firstKgStart) {
		Matcher range = KG_RANGE.matcher(size);
		while (range.find()) {
			if (firstKgStart >= range.start() && firstKgStart < range.end()) {
				return Optional.of(range.toMatchResult());
			}
		}
		return Optional.empty();
	}

	/** int 로 안전하게 읽을 수 없는 kg 숫자인지. 원문 오류로 보고 확인 안 됨으로 둔다 */
	private static boolean isTooLong(String digits) {
		return digits.length() > MAX_KG_DIGITS;
	}

	/**
	 * kg 와 함께 쓰인 크기 단어가 정하는 상한. 중소형 계열은 중형까지, 슬래시로 잇지 않은 "소형"은 소형까지.
	 */
	private static Optional<SizeAllowance> sizeWord(String size) {
		if (MEDIUM_AND_SMALL.matcher(size).find()) {
			return Optional.of(SizeAllowance.UP_TO_MEDIUM);
		}
		if (size.contains("소형") && !size.contains("/")) {
			return Optional.of(SizeAllowance.UP_TO_SMALL);
		}
		return Optional.empty();
	}

	/**
	 * "모두 가능"이어도 conditions 에 큰 개 제한이 있으면 낮춘다. 명시적 금지는 중형까지, 조건부 허용은 조건 있음.
	 */
	private static SizeAllowance ofAllAllowed(String conditions) {
		if (LARGE_DOG_BANNED.matcher(conditions).find()) {
			return SizeAllowance.UP_TO_MEDIUM;
		}
		if (LARGE_DOG_RESTRICTED.matcher(conditions).find()) {
			return SizeAllowance.CONDITIONAL;
		}
		return SizeAllowance.LARGE_OK;
	}

	/**
	 * 허용 상한 체중으로 분류한다. "미만"은 N 을 포함하지 않으므로 25kg 미만은 중형까지, 25kg 이하는 대형 가능이다.
	 * 체중 표 값이며, kg 원문의 최종 값은 {@link #byKg} 가 정한다.
	 * @param exclusive 원문에 "미만"이 있는지
	 */
	private static SizeAllowance byWeight(int kg, boolean exclusive) {
		if (isLarge(kg, exclusive)) {
			return SizeAllowance.LARGE_OK;
		}
		return kg > 10 ? SizeAllowance.UP_TO_MEDIUM : SizeAllowance.UP_TO_SMALL;
	}

	/** 상한 체중이 대형(25kg 이상)을 받는지. "미만"이면 N 을 포함하지 않는다 */
	private static boolean isLarge(int kg, boolean exclusive) {
		return exclusive ? kg > 25 : kg >= 25;
	}

	private static String normalize(String text) {
		return text.strip().toLowerCase(Locale.ROOT).replace("㎏", "kg").replace("㎝", "cm");
	}

}
