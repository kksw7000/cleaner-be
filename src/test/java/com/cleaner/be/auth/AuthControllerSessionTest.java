package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.cleaner.be.auth.dto.LoginRequest;
import com.cleaner.be.auth.dto.LoginResponse;
import com.cleaner.be.auth.dto.NaverOAuthCallbackRequest;
import com.cleaner.be.auth.dto.TokenResponse;

/** JWT 로그인 HTTP 응답과 refresh token 쿠키를 검증합니다. */
class AuthControllerSessionTest {

	/** 로그인 성공 시 상태 코드와 회원 이름·권한 JSON을 반환하고 세션 대신 쿠키를 설정합니다. */
	@Test
	void loginReturnsJwtTokensInsteadOfCreatingASession() throws Exception {
		AuthService authService = mock(AuthService.class);
		RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
		JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
		Member member = mock(Member.class);
		TokenResponse tokens = new TokenResponse("access", "Bearer", 1800L, "login@example.com", "test-user", Role.USER);
		LoginRequest request = new LoginRequest("login@example.com", "Password!1");
		when(authService.login(request)).thenReturn(new LoginResponse(1L, "login@example.com", "name"));
		when(authService.getMember(1L)).thenReturn(member);
		when(refreshTokenService.issueTokens(member)).thenReturn(new IssuedTokens(tokens, "refresh"));
		when(tokenProvider.getRefreshTokenValiditySeconds()).thenReturn(1209600L);

		AuthController controller = new AuthController(authService, mock(OAuthService.class), refreshTokenService, tokenProvider,
			mock(NaverOAuthTokenVerifier.class), mock(NaverOAuthDisconnectService.class),
			true, "Strict", "http://localhost:3000", "http://localhost:3000/auth/naver/callback");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(post("/api/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"login@example.com\",\"password\":\"Password!1\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value("login@example.com"))
			.andExpect(jsonPath("$.name").value("test-user"))
			.andExpect(jsonPath("$.role").value("USER"))
			.andExpect(cookie().exists("refresh_token"));
	}

	/** Refresh와 로그아웃은 허용된 Origin이 없거나 일치하지 않으면 처리하지 않습니다. */
	@Test
	void cookieAuthenticationEndpointsRejectUntrustedOrigins() throws Exception {
		AuthService authService = mock(AuthService.class);
		RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
		AuthController controller = new AuthController(authService, mock(OAuthService.class), refreshTokenService,
			mock(JwtTokenProvider.class), mock(NaverOAuthTokenVerifier.class),
			mock(NaverOAuthDisconnectService.class), true, "Strict", "http://localhost:3000",
			"http://localhost:3000/auth/naver/callback");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(post("/api/auth/refresh")
				.header(HttpHeaders.ORIGIN, "https://untrusted.example"))
			.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/auth/logout"))
			.andExpect(status().isForbidden());

		verify(refreshTokenService, never()).rotate(org.mockito.ArgumentMatchers.any());
		verify(refreshTokenService, never()).revoke(org.mockito.ArgumentMatchers.any());
	}

	/** 허용된 프론트엔드 Origin은 정상 Refresh 흐름을 진행합니다. */
	@Test
	void cookieAuthenticationEndpointsAcceptConfiguredOrigin() throws Exception {
		RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
		JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
		TokenResponse tokens = new TokenResponse("access", "Bearer", 1800L, "login@example.com", "test-user", Role.USER);
		when(refreshTokenService.rotate("refresh")).thenReturn(java.util.Optional.of(new IssuedTokens(tokens, "next-refresh")));
		when(tokenProvider.getRefreshTokenValiditySeconds()).thenReturn(1209600L);
		AuthController controller = new AuthController(mock(AuthService.class), mock(OAuthService.class),
			refreshTokenService, tokenProvider, mock(NaverOAuthTokenVerifier.class),
			mock(NaverOAuthDisconnectService.class), true, "Strict", "http://localhost:3000",
			"http://localhost:3000/auth/naver/callback");
		MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

		mockMvc.perform(post("/api/auth/refresh")
				.cookie(new jakarta.servlet.http.Cookie("refresh_token", "refresh"))
				.header(HttpHeaders.ORIGIN, "http://localhost:3000"))
			.andExpect(status().isOk())
			.andExpect(cookie().exists("refresh_token"));
	}

	/** 탈퇴는 JWT 인증 principal의 회원 ID만 사용하고 인증 정보가 없으면 거부합니다. */
	@Test
	void withdrawRequiresAuthenticatedMemberId() {
		AuthService authService = mock(AuthService.class);
		AuthController controller = new AuthController(authService, mock(OAuthService.class),
			mock(RefreshTokenService.class), mock(JwtTokenProvider.class),
			mock(NaverOAuthTokenVerifier.class), mock(NaverOAuthDisconnectService.class),
			true, "Strict", "http://localhost:3000", "http://localhost:3000/auth/naver/callback");

		assertThatThrownBy(() -> controller.withdraw(null)).isInstanceOf(InvalidCredentialsException.class);

		controller.withdraw(42L);
		verify(authService).withdraw(42L);
	}

	/** Rejects an untrusted callback state before exchanging its authorization code. */
	@Test
	void naverPostCallbackRejectsStateNotIssuedByTheServer() {
		NaverOAuthTokenVerifier tokenVerifier = mock(NaverOAuthTokenVerifier.class);
		AuthController controller = new AuthController(mock(AuthService.class), mock(OAuthService.class),
			mock(RefreshTokenService.class), mock(JwtTokenProvider.class), tokenVerifier,
			mock(NaverOAuthDisconnectService.class), true, "Strict", "http://localhost:3000",
			"http://localhost:3000/auth/naver/callback");

		assertThrows(InvalidCredentialsException.class,
			() -> controller.naverOAuthCallback(new NaverOAuthCallbackRequest("code", "request-state"), "cookie-state"));

		verify(tokenVerifier, never()).exchangeAuthorizationCode("code", "request-state");
	}

	/** Confirms a successful callback issues the disconnect token and clears the state cookie at matching paths. */
	@Test
	void naverPostCallbackSetsDisconnectCookieAndClearsStateCookie() {
		OAuthService oauthService = mock(OAuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = mock(NaverOAuthTokenVerifier.class);
		JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
		TokenResponse tokens = new TokenResponse("internal-access", "Bearer", 1800L, "member@example.com", "Member", Role.USER);
		when(tokenVerifier.exchangeAuthorizationCode("code", "state")).thenReturn("naver-access-token");
		when(oauthService.login("naver", "naver-access-token")).thenReturn(new IssuedTokens(tokens, "refresh-token"));
		when(tokenProvider.getRefreshTokenValiditySeconds()).thenReturn(1209600L);
		AuthController controller = new AuthController(mock(AuthService.class), oauthService,
			mock(RefreshTokenService.class), tokenProvider, tokenVerifier,
			mock(NaverOAuthDisconnectService.class), true, "Strict", "http://localhost:3000",
			"http://localhost:3000/auth/naver/callback");

		var response = controller.naverOAuthCallback(new NaverOAuthCallbackRequest("code", "state"), "state");
		var cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);

		assertTrue(cookies.stream().anyMatch(cookie -> cookie.startsWith("naver_access_token=naver-access-token;")
			&& cookie.contains("Path=/api/auth/naver/disconnect")));
		assertTrue(cookies.stream().anyMatch(cookie -> cookie.startsWith("naver_oauth_state=;")
			&& cookie.contains("Path=/api/auth") && cookie.contains("Max-Age=0")));
		assertTrue(cookies.stream().anyMatch(cookie -> cookie.startsWith("refresh_token=refresh-token;")));
	}

}
