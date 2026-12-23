package com.cleaner.be.auth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import com.cleaner.be.auth.dto.TokenResponse;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Kakao 인증 성공 후 내부 토큰을 발급하고 고정된 프런트 콜백으로 결과를 전달합니다. */
@Component
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

	private final OAuthService oauthService;
	private final JwtTokenProvider jwtTokenProvider;
	private final boolean refreshCookieSecure;
	private final String refreshCookieSameSite;
	private final String frontendCallbackUrl;

	public OAuth2LoginSuccessHandler(
		OAuthService oauthService,
		JwtTokenProvider jwtTokenProvider,
		@Value("${jwt.refresh-cookie-secure}") boolean refreshCookieSecure,
		@Value("${jwt.refresh-cookie-same-site}") String refreshCookieSameSite,
		@Value("${app.oauth.kakao.frontend-callback-url}") String frontendCallbackUrl) {
		this.oauthService = oauthService;
		this.jwtTokenProvider = jwtTokenProvider;
		this.refreshCookieSecure = refreshCookieSecure;
		this.refreshCookieSameSite = refreshCookieSameSite;
		this.frontendCallbackUrl = frontendCallbackUrl;
	}

	/** Kakao 사용자 ID로 회원을 찾거나 생성한 뒤 서비스 JWT와 HttpOnly Refresh Token 쿠키를 발급합니다. */
	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
		Authentication authentication) throws IOException, ServletException {
		if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)
			|| !"kakao".equals(oauthToken.getAuthorizedClientRegistrationId())) {
			invalidateSession(request);
			redirectWithError(response, "oauth_login_failed");
			return;
		}

		OAuth2User principal = oauthToken.getPrincipal();
		OAuthUserInfo userInfo = new OAuthUserInfo(
			principal.getAttribute("id"),
			principal.getAttribute("email"),
			principal.getAttribute("name"));

		IssuedTokens issuedTokens;
		try {
			issuedTokens = oauthService.loginWithUserInfo("kakao", userInfo);
		} catch (OAuthEmailAlreadyRegisteredException exception) {
			invalidateSession(request);
			redirectWithError(response, "oauth_email_exists");
			return;
		} catch (SuspendedMemberException exception) {
			invalidateSession(request);
			redirectWithError(response, "account_suspended");
			return;
		} catch (InvalidCredentialsException exception) {
			invalidateSession(request);
			redirectWithError(response, "invalid_oauth_profile");
			return;
		}

		TokenResponse tokenResponse = issuedTokens.accessTokenResponse();
		response.addHeader(HttpHeaders.SET_COOKIE,
			refreshCookie(issuedTokens.refreshToken(), jwtTokenProvider.getRefreshTokenValiditySeconds()).toString());
		invalidateSession(request);
		response.sendRedirect(successRedirectUrl(tokenResponse));
	}

	/** Refresh Token을 기존 로그인과 같은 HttpOnly·SameSite·Secure 정책으로 설정합니다. */
	private ResponseCookie refreshCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from("refresh_token", value)
			.httpOnly(true)
			.secure(refreshCookieSecure)
			.sameSite(refreshCookieSameSite)
			.path("/api/auth")
			.maxAge(maxAgeSeconds)
			.build();
	}

	/** Access Token과 필요한 공개 회원 정보를 URL fragment에 넣어 서버 로그와 HTTP 요청에서 분리합니다. */
	private String successRedirectUrl(TokenResponse tokenResponse) {
		String fragment = "accessToken=" + encode(tokenResponse.accessToken())
			+ "&tokenType=" + encode(tokenResponse.tokenType())
			+ "&accessTokenExpiresIn=" + tokenResponse.accessTokenExpiresIn()
			+ "&email=" + encode(tokenResponse.email())
			+ "&name=" + encode(tokenResponse.name())
			+ "&role=" + encode(tokenResponse.role().name());
		return frontendCallbackUrl + "#" + fragment;
	}

	/** URL fragment 값에 포함될 수 있는 이메일·이름 문자열을 UTF-8로 인코딩합니다. */
	private String encode(String value) {
		return UriUtils.encodeQueryParam(value, StandardCharsets.UTF_8);
	}

	/** 로그인 성공 뒤 OAuth 임시 세션을 폐기해 서비스 인증은 JWT만 사용하도록 합니다. */
	private void invalidateSession(HttpServletRequest request) {
		if (request.getSession(false) != null) {
			request.getSession(false).invalidate();
		}
	}

	/** 회원 상태에 따른 내부 예외 문구를 노출하지 않고 정해진 오류 코드만 프런트에 전달합니다. */
	private void redirectWithError(HttpServletResponse response, String errorCode) throws IOException {
		response.sendRedirect(frontendCallbackUrl + "#error=" + errorCode);
	}
}
