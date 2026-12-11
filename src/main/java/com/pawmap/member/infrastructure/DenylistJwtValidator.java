package com.pawmap.member.infrastructure;

import com.pawmap.member.application.AccessTokenDenylist;
import com.pawmap.member.domain.MemberId;
import com.pawmap.member.domain.MemberRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 로그아웃(jti 단위)으로 무효가 된 토큰, 회원 토큰 세대보다 낮은 세대({@code gen})의 토큰(정지·재사용 감지 등), 필수 클레임
 * ({@code jti}, 숫자 {@code sub}, 숫자 {@code gen}, 알려진 {@code role})이 없는 토큰을 거부한다.
 * <p>
 * 무효 목록 저장소(Redis)에 닿지 못하면 토큰을 거부한다(fail closed). 공개 조회 API는 토큰을 보지 않으므로 영향이 없다.
 */
class DenylistJwtValidator implements OAuth2TokenValidator<Jwt> {

	private static final Logger log = LoggerFactory.getLogger(DenylistJwtValidator.class);

	private static final OAuth2TokenValidatorResult REVOKED = failure("무효가 된 토큰입니다");

	private static final OAuth2TokenValidatorResult MALFORMED = failure("필수 클레임이 없는 토큰입니다");

	private static final OAuth2TokenValidatorResult UNAVAILABLE = failure("토큰 무효 여부를 확인할 수 없습니다");

	private final AccessTokenDenylist denylist;

	DenylistJwtValidator(AccessTokenDenylist denylist) {
		this.denylist = denylist;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		String jti = jwt.getId();
		MemberId memberId = memberIdOf(jwt);
		Long generation = generationOf(jwt);
		if (jti == null || jti.isBlank() || memberId == null || generation == null || !knownRole(jwt)) {
			return MALFORMED;
		}
		try {
			if (denylist.isDenied(jti) || generation < denylist.currentGeneration(memberId)) {
				return REVOKED;
			}
			return OAuth2TokenValidatorResult.success();
		}
		catch (RuntimeException e) {
			// 토큰 값은 남기지 않는다. 저장소 장애(AuthUnavailableException)를 포함해 확인할 수 없으면 거부한다
			log.warn("액세스 토큰 무효 목록을 확인할 수 없어 토큰을 거부합니다: {}", e.getClass().getSimpleName());
			return UNAVAILABLE;
		}
	}

	private static boolean knownRole(Jwt jwt) {
		String role = jwt.getClaimAsString("role");
		for (MemberRole candidate : MemberRole.values()) {
			if (candidate.name().equals(role)) {
				return true;
			}
		}
		return false;
	}

	private static Long generationOf(Jwt jwt) {
		Object claim = jwt.getClaim(JwtTokenIssuer.GENERATION_CLAIM);
		return claim instanceof Number number && number.longValue() >= 0 ? number.longValue() : null;
	}

	private static MemberId memberIdOf(Jwt jwt) {
		try {
			return new MemberId(Long.parseLong(jwt.getSubject()));
		}
		catch (RuntimeException e) {
			return null;
		}
	}

	private static OAuth2TokenValidatorResult failure(String description) {
		return OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, description, null));
	}

}
