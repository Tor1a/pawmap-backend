package com.pawmap.place.domain;

import java.util.Locale;
import java.util.Optional;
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
 * <li>"소형/대형" (중형이 빠짐) → 조건 있음</li>
 * <li>구역마다 대형견 허용과 불가가 섞임(바로 뒤에 부정어가 없는 "대형견 전용·가능" + "사이트·구역·N번 :" + 대형견 제외 문장) →
 * 조건 있음. 아래 대형견 제외 보정을 하지 않는다</li>
 * <li>N kg → 체중 표(N 이 9자리를 넘으면 원문 오류로 보고 확인 안 됨). 크기 단어도 있으면 더 좁은 쪽(중소형 계열은 중형까지, 슬래시 없는 "소형"은 소형까지)</li>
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
				|| size.contains("소형/대형")) {
			return SizeAllowance.CONDITIONAL;
		}
		Matcher kg = KG.matcher(size);
		if (kg.find()) {
			if (kg.group(1).length() > MAX_KG_DIGITS) {
				return SizeAllowance.UNKNOWN;
			}
			SizeAllowance byWeight = byWeight(Integer.parseInt(kg.group(1)), size.contains("미만"));
			return sizeWord(size).map(byWeight::narrowerOf).orElse(byWeight);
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
	 * @param exclusive 원문에 "미만"이 있는지
	 */
	private static SizeAllowance byWeight(int kg, boolean exclusive) {
		boolean large = exclusive ? kg > 25 : kg >= 25;
		if (large) {
			return SizeAllowance.LARGE_OK;
		}
		return kg > 10 ? SizeAllowance.UP_TO_MEDIUM : SizeAllowance.UP_TO_SMALL;
	}

	private static String normalize(String text) {
		return text.strip().toLowerCase(Locale.ROOT).replace("㎏", "kg").replace("㎝", "cm");
	}

}
