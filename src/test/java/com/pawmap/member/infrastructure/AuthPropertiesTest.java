package com.pawmap.member.infrastructure;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthPropertiesTest {

	private static final String SECRET_32 = "0123456789abcdef0123456789abcdef";

	private static AuthProperties properties(String secret) {
		return new AuthProperties(secret, List.of("http://localhost:5173/auth/callback"), true,
				new AuthProperties.Provider("kakao-id", "kakao-client-secret"),
				new AuthProperties.Provider("naver-id", "naver-client-secret"));
	}

	@Test
	void secretShorterThan32BytesFailsWithoutLeakingIt() {
		String shortSecret = "0123456789abcdef0123456789abcde"; // 31바이트

		assertThatThrownBy(() -> properties(shortSecret)).isInstanceOf(IllegalStateException.class)
			.hasMessage("pawmap.auth.jwt-secret(JWT_SECRET)은 32바이트 이상이어야 합니다")
			.hasMessageNotContaining(shortSecret);
	}

	@Test
	void missingSecretFails() {
		assertThatThrownBy(() -> properties(null)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> properties("")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void secretOf32BytesIsAccepted() {
		assertThat(properties(SECRET_32).jwtSecret()).isEqualTo(SECRET_32);
	}

	@Test
	void toStringHidesSecrets() {
		String text = properties(SECRET_32).toString();

		assertThat(text).doesNotContain(SECRET_32, "kakao-client-secret", "naver-client-secret");
		assertThat(text).contains("kakao-id", "naver-id");
	}

	@Test
	void missingOptionalValuesAreNormalized() {
		AuthProperties properties = new AuthProperties(SECRET_32, null, false, null, null);

		assertThat(properties.allowedRedirectUris()).isEmpty();
		assertThat(properties.kakao().clientId()).isNull();
		assertThat(properties.naver().clientSecret()).isNull();
	}

}
