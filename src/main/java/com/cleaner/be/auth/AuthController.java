package com.cleaner.be.auth;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.cleaner.be.auth.dto.LoginRequest;
import com.cleaner.be.auth.dto.NaverOAuthCallbackRequest;
import com.cleaner.be.auth.dto.OAuthLoginRequest;
import com.cleaner.be.auth.dto.SignupRequest;
import com.cleaner.be.auth.dto.SignupResponse;
import com.cleaner.be.auth.dto.TokenResponse;

import jakarta.validation.Valid;

/**
 * 인증 요청의 시작점입니다.
 * 로그인과 소셜 로그인은 토큰을 발급해 응답하고, 토큰 갱신과 로그아웃은 Refresh Token 쿠키를 사용합니다.
 * Access Token은 응답 본문으로, Refresh Token은 JavaScript에서 읽을 수 없는 HTTP 전용 쿠키로 분리합니다.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;
	private final OAuthService oauthService;
	private final NaverOAuthTokenVerifier naverOAuthTokenVerifier;
	private final NaverOAuthDisconnectService naverOAuthDisconnectService;
	private final RefreshTokenService refreshTokenService;
	private final JwtTokenProvider jwtTokenProvider;
	private final boolean refreshCookieSecure;
	private final String refreshCookieSameSite;
	private final Set<String> allowedOrigins;
	private final String naverFrontendRedirectUri;

	public AuthController(AuthService authService, OAuthService oauthService, RefreshTokenService refreshTokenService,
		JwtTokenProvider jwtTokenProvider,
		NaverOAuthTokenVerifier naverOAuthTokenVerifier,
		NaverOAuthDisconnectService naverOAuthDisconnectService,
		@Value("${jwt.refresh-cookie-secure}") boolean refreshCookieSecure,
		@Value("${jwt.refresh-cookie-same-site}") String refreshCookieSameSite,
		@Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins,
		@Value("${naver.frontend-redirect-uri:http://localhost:3000/auth/naver/callback}") String naverFrontendRedirectUri) {
		this.authService = authService;
		this.oauthService = oauthService;
		this.naverOAuthTokenVerifier = naverOAuthTokenVerifier;
		this.naverOAuthDisconnectService = naverOAuthDisconnectService;
		this.refreshTokenService = refreshTokenService;
		this.jwtTokenProvider = jwtTokenProvider;
		this.refreshCookieSecure = refreshCookieSecure;
		this.refreshCookieSameSite = refreshCookieSameSite;
		this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
			.map(String::trim).filter(origin -> !origin.isEmpty()).collect(Collectors.toUnmodifiableSet());
		this.naverFrontendRedirectUri = naverFrontendRedirectUri;
	}

	/** 검증된 회원가입 요청을 AuthService에 전달하고 생성된 공개 회원 정보를 반환합니다. */
	@PostMapping("/signup")
	@ResponseStatus(HttpStatus.CREATED)
	public SignupResponse signup(@Valid @RequestBody SignupRequest request) {
		return authService.signup(request);
	}

	/**
	 * 이메일/비밀번호 로그인 흐름입니다.
	 * 요청값 검증 → 회원 인증 → Access/Refresh Token 발급 → Access Token 응답 및 Refresh Token 쿠키 설정 순으로 처리합니다.
	 */
	@PostMapping("/login")
	public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
		Long memberId = authService.login(request).id();
		return tokenResponse(refreshTokenService.issueTokens(authService.getMember(memberId)));
	}

	/** 제공자 이름과 외부 Access Token을 OAuthService에 전달해 내부 토큰 쌍으로 교환합니다. */
	@PostMapping("/oauth/{provider}")
	public ResponseEntity<TokenResponse> oauthLogin(@PathVariable String provider, @Valid @RequestBody OAuthLoginRequest request) {
		return tokenResponse(oauthService.login(provider, request.accessToken()));
	}

	/** 네이버 Authorization Code를 서버가 네이버에 교환하고 기존 OAuth 회원 흐름으로 내부 토큰을 발급합니다. */
	@PostMapping("/oauth/naver/callback")
	public ResponseEntity<TokenResponse> naverOAuthCallback(@Valid @RequestBody NaverOAuthCallbackRequest request,
		@CookieValue(name = "naver_oauth_state", required = false) String expectedState) {
		if (expectedState == null || !expectedState.equals(request.state())) {
			throw new InvalidCredentialsException();
		}
		// 네이버 Access Token은 브라우저로 직접 노출하지 않고 서버 내부에서만 사용자 검증에 사용합니다.
		String accessToken = naverOAuthTokenVerifier.exchangeAuthorizationCode(request.code(), request.state());
		return naverOAuthTokenResponse(oauthService.login("naver", accessToken), accessToken);
	}

	/** 네이버 개발자 센터가 지정한 백엔드 callback URL에서 Authorization Code를 받고 프런트엔드로 로그인 완료를 전달합니다. */
	@GetMapping("/naver/callback")
	public ResponseEntity<Void> naverBackendCallback(
		@RequestParam String code,
		@RequestParam String state,
		@CookieValue(name = "naver_oauth_state", required = false) String expectedState) {
		// 1. 쿠키에 보관된 state와 네이버가 돌려준 state가 다르면 로그인 교환을 시작하지 않습니다.
		if (expectedState == null || !expectedState.equals(state)) {
			throw new InvalidCredentialsException();
		}
		// 2. 서버가 Authorization Code를 네이버 Access Token으로 교환하고 기존 OAuth 회원 흐름을 수행합니다.
		String accessToken = naverOAuthTokenVerifier.exchangeAuthorizationCode(code, state);
		IssuedTokens tokens = oauthService.login("naver", accessToken);
		// 3. 브라우저에 토큰 쿠키를 저장하고 프런트엔드는 별도 콜백에서 내부 세션 복구를 요청합니다.
		return ResponseEntity.status(HttpStatus.FOUND)
			.headers(headers -> headers.addAll(naverOAuthCookieHeaders(tokens, accessToken)))
			.header(HttpHeaders.LOCATION, naverFrontendRedirectUri + "?naver=success")
			.build();
	}

	/** 네이버 연결 해제 callback URL이 직접 호출될 때는 계정 삭제를 하지 않고 프런트엔드 콜백으로 안내합니다. */
	@GetMapping("/naver/disconnect")
	public ResponseEntity<Void> naverDisconnectCallback() {
		return ResponseEntity.status(HttpStatus.FOUND)
			.header(HttpHeaders.LOCATION, naverFrontendRedirectUri.replace("/auth/naver/callback", "/mypage"))
			.build();
	}

	/** 인증된 네이버 회원의 토큰을 네이버에 폐기하고 내부 계정까지 일관되게 삭제합니다. */
	@PostMapping("/naver/disconnect")
	public ResponseEntity<Void> disconnectNaverMember(
		@AuthenticationPrincipal Long memberId,
		@CookieValue(name = "naver_access_token", required = false) String accessToken) {
		naverOAuthDisconnectService.disconnect(memberId, accessToken);
		return ResponseEntity.noContent()
			.header(HttpHeaders.SET_COOKIE, refreshCookie("", 0).toString())
			.header(HttpHeaders.SET_COOKIE, naverAccessCookie("", 0).toString())
			.build();
	}

	/**
	 * Access Token이 만료됐을 때 브라우저가 자동 전송한 Refresh Token 쿠키로 토큰을 갱신합니다.
	 * Refresh Token도 함께 교체해, 탈취된 이전 토큰을 장기간 재사용할 위험을 줄입니다.
	 */
	@PostMapping("/refresh")
	public ResponseEntity<TokenResponse> refresh(@CookieValue(name = "refresh_token", required = false) String refreshToken,
		@RequestHeader(value = HttpHeaders.ORIGIN, required = false) String origin) {
		validateCookieRequestOrigin(origin);
		return refreshTokenService.rotate(refreshToken).map(this::tokenResponse)
			.orElseThrow(InvalidCredentialsException::new);
	}

	/**
	 * Refresh Token 세션을 서버에서 폐기하고 브라우저 쿠키를 제거합니다.
	 * Refresh Token 쿠키의 만료 시간을 0으로 내려 브라우저에서 제거하고, 클라이언트는 응답 후 localStorage의 Access Token을 삭제해야 합니다.
	 */
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@CookieValue(name = "refresh_token", required = false) String refreshToken,
		@RequestHeader(value = HttpHeaders.ORIGIN, required = false) String origin) {
		validateCookieRequestOrigin(origin);
		refreshTokenService.revoke(refreshToken);
		return ResponseEntity.noContent()
			.header(HttpHeaders.SET_COOKIE, refreshCookie("", 0).toString())
			.build();
	}

	/**
	 * JWT 필터가 인증 principal로 제공한 회원 ID만 사용해 현재 사용자의 계정을 삭제합니다.
	 * principal이 없으면 계정 삭제를 거부합니다.
	 */
	@DeleteMapping("/withdraw")
	public ResponseEntity<Void> withdraw(@AuthenticationPrincipal Long memberId) {
		if (memberId == null) {
			throw new InvalidCredentialsException();
		}
		authService.withdraw(memberId);
		return ResponseEntity.noContent().build();
	}

	/** Access Token은 본문에, Refresh Token은 보안 속성이 설정된 쿠키에 분리해 전달합니다. */
	private ResponseEntity<TokenResponse> tokenResponse(IssuedTokens tokens) {
		// Refresh Token은 XSS로부터 보호하기 위해 응답 본문이 아닌 HTTP 전용 쿠키로만 전달합니다.
		ResponseCookie refreshCookie = refreshCookie(tokens.refreshToken(), jwtTokenProvider.getRefreshTokenValiditySeconds());
		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(tokens.accessTokenResponse());
	}

	/** Issues the refresh and disconnect cookies while clearing the callback state cookie. */
	private ResponseEntity<TokenResponse> naverOAuthTokenResponse(IssuedTokens tokens, String naverAccessToken) {
		return ResponseEntity.ok()
			.headers(headers -> headers.addAll(naverOAuthCookieHeaders(tokens, naverAccessToken)))
			.body(tokens.accessTokenResponse());
	}

	/** Shares identical refresh, state-clear, and disconnect cookie headers between both callback routes. */
	private HttpHeaders naverOAuthCookieHeaders(IssuedTokens tokens, String naverAccessToken) {
		HttpHeaders headers = new HttpHeaders();
		headers.add(HttpHeaders.SET_COOKIE,
			refreshCookie(tokens.refreshToken(), jwtTokenProvider.getRefreshTokenValiditySeconds()).toString());
		headers.add(HttpHeaders.SET_COOKIE, naverOAuthStateCookie("", 0).toString());
		headers.add(HttpHeaders.SET_COOKIE, naverAccessCookie(naverAccessToken).toString());
		return headers;
	}

	/** 발급과 로그아웃 쿠키가 같은 보안 속성을 사용하도록 생성 경로를 한곳에 둡니다. */
	private ResponseCookie refreshCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from("refresh_token", value)
			.httpOnly(true)
			.secure(refreshCookieSecure)
			.sameSite(refreshCookieSameSite)
			.path("/api/auth")
			.maxAge(maxAgeSeconds)
			.build();
	}

	/** Creates or clears the state cookie at the same `/api/auth` path used by the configuration endpoint. */
	private ResponseCookie naverOAuthStateCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from("naver_oauth_state", value)
			.httpOnly(true)
			.secure(naverFrontendRedirectUri.startsWith("https://"))
			.sameSite(refreshCookieSameSite)
			.path("/api/auth")
			.maxAge(maxAgeSeconds)
			.build();
	}

	/** Issues the Naver token only to its disconnect endpoint, matching the path used when clearing it. */
	private ResponseCookie naverAccessCookie(String value) {
		return naverAccessCookie(value, 2592000);
	}

	/** Creates or clears the disconnect token cookie with identical attributes so the browser targets the same cookie. */
	private ResponseCookie naverAccessCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from("naver_access_token", value)
			.httpOnly(true)
			.secure(naverFrontendRedirectUri.startsWith("https://"))
			.sameSite(refreshCookieSameSite)
			.path("/api/auth/naver/disconnect")
			.maxAge(maxAgeSeconds)
			.build();
	}

	/** 쿠키가 자동 첨부되는 인증 요청은 허용된 브라우저 출처에서만 처리합니다. */
	private void validateCookieRequestOrigin(String origin) {
		if (origin == null || !allowedOrigins.contains(origin)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Request origin is not allowed");
		}
	}
}
