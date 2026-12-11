package com.pawmap.member.application;

import java.time.Instant;
import java.util.UUID;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.member.domain.Member;
import com.pawmap.member.domain.MemberRepository;
import com.pawmap.member.domain.MemberStatus;
import com.pawmap.member.domain.Nickname;
import com.pawmap.member.domain.SocialAccount;
import com.pawmap.member.domain.SocialProvider;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MemberSuspensionServiceIntegrationTest {

	@Autowired
	MemberSuspensionService memberSuspensionService;

	@Autowired
	MemberRepository memberRepository;

	@Autowired
	TokenService tokenService;

	@Autowired
	JwtDecoder jwtDecoder;

	@MockitoSpyBean
	RefreshTokenStore refreshTokenStore;

	@Test
	void redisFailureRollsBackSuspensionAndRetrySucceeds() {
		Member member = memberRepository.save(Member.join(
				new SocialAccount(SocialProvider.KAKAO, UUID.randomUUID().toString()), new Nickname("초코맘"), Instant.now()));
		IssuedTokens tokens = tokenService.issue(member);
		doThrow(new AuthUnavailableException("down", new RuntimeException())).doCallRealMethod()
			.when(refreshTokenStore)
			.revokeAllAndBumpGeneration(any());

		assertThatThrownBy(() -> memberSuspensionService.suspend(member.id().value()))
			.isInstanceOf(AuthUnavailableException.class);
		assertThat(memberRepository.findById(member.id()).orElseThrow().status()).isEqualTo(MemberStatus.ACTIVE);
		assertThat(jwtDecoder.decode(tokens.accessToken())).isNotNull();

		memberSuspensionService.suspend(member.id().value());

		assertThat(memberRepository.findById(member.id()).orElseThrow().status()).isEqualTo(MemberStatus.SUSPENDED);
		assertThatThrownBy(() -> jwtDecoder.decode(tokens.accessToken())).isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> tokenService.refresh(tokens.refreshToken()))
			.isInstanceOf(InvalidRefreshTokenException.class);
		assertThatThrownBy(() -> tokenService.issue(member)).isInstanceOf(MemberSuspendedException.class);
	}

	@Test
	void unknownMemberIsNotFound() {
		assertThatThrownBy(() -> memberSuspensionService.suspend(Long.MAX_VALUE))
			.isInstanceOf(MemberNotFoundException.class);
	}

}
