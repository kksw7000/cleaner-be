package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.cleaner.be.auth.dto.SignupRequest;
import com.cleaner.be.auth.dto.SignupResponse;

/** Refresh Token 회전·재사용 감지·로그아웃 폐기를 검증합니다. */
@SpringBootTest
@Transactional
class RefreshTokenServiceTest {

	@Autowired
	private AuthService authService;

	@Autowired
	private RefreshTokenService refreshTokenService;

	/** 회전된 이전 토큰의 재사용은 세션 전체를 폐기합니다. */
	@Test
	void reusedRefreshTokenRevokesItsTokenFamily() {
		SignupResponse signup = authService.signup(
			new SignupRequest("rotation@example.com", "Password!1", "회전 사용자", "010-5555-1212"));
		Member member = authService.getMember(signup.id());
		IssuedTokens original = refreshTokenService.issueTokens(member);

		IssuedTokens rotated = refreshTokenService.rotate(original.refreshToken()).orElseThrow();

		assertThat(refreshTokenService.rotate(original.refreshToken())).isEmpty();
		assertThat(refreshTokenService.rotate(rotated.refreshToken())).isEmpty();
	}

	/** 로그아웃은 서버 세션을 폐기해 보유 중인 Refresh Token의 갱신도 차단합니다. */
	@Test
	void logoutRevokesRefreshTokenSession() {
		SignupResponse signup = authService.signup(
			new SignupRequest("logout-refresh@example.com", "Password!1", "로그아웃 사용자", "010-5555-3434"));
		IssuedTokens issued = refreshTokenService.issueTokens(authService.getMember(signup.id()));

		refreshTokenService.revoke(issued.refreshToken());

		assertThat(refreshTokenService.rotate(issued.refreshToken())).isEmpty();
	}

	/** 로그아웃 후에는 이미 발급된 Access Token도 서버에서 차단합니다. */
	@Test
	void logoutRevokesExistingAccessToken() {
		SignupResponse signup = authService.signup(
			new SignupRequest("logout-access@example.com", "Password!1", "로그아웃 사용자", "010-5555-4545"));
		IssuedTokens issued = refreshTokenService.issueTokens(authService.getMember(signup.id()));
		String accessToken = issued.accessTokenResponse().accessToken();

		assertThat(refreshTokenService.isAccessTokenSessionActive(accessToken)).isTrue();

		refreshTokenService.revoke(issued.refreshToken());

		assertThat(refreshTokenService.isAccessTokenSessionActive(accessToken)).isFalse();
	}
}
