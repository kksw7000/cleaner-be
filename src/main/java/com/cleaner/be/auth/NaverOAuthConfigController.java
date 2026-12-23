package com.cleaner.be.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import java.time.Duration;
import java.util.UUID;

import com.cleaner.be.auth.dto.NaverOAuthConfigResponse;

/** 네이버 로그인 화면 초기화에 필요한 공개 설정만 제공하고 비밀 키는 노출하지 않습니다. */
@RestController
@RequestMapping("/api/auth/oauth/naver")
public class NaverOAuthConfigController {

	private final String clientId;
	private final String redirectUri;

	public NaverOAuthConfigController(
		@Value("${naver.client-id:}") String clientId,
		@Value("${naver.redirect-uri:}") String redirectUri) {
		this.clientId = clientId;
		this.redirectUri = redirectUri;
	}

	/** 네이버 애플리케이션 설정이 완료된 경우에만 공개 로그인 설정을 반환합니다. */
	@GetMapping("/config")
	public NaverOAuthConfigResponse naverOAuthConfig(HttpServletResponse response) {
		if (clientId.isBlank() || redirectUri.isBlank()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Naver OAuth is not configured");
		}
		// 1. 서버가 예측 불가능한 state를 생성하고 짧은 시간만 유효한 HttpOnly 쿠키에 보관합니다.
		String state = UUID.randomUUID().toString();
		boolean secureRedirect = redirectUri.startsWith("https://");
		ResponseCookie stateCookie = ResponseCookie.from("naver_oauth_state", state)
			.httpOnly(true)
			.secure(secureRedirect)
			// Netlify와 Render는 서로 다른 사이트이므로 운영 HTTPS에서는 브라우저가 네이버 콜백으로 쿠키를 보내도록 None을 사용합니다.
			.sameSite(secureRedirect ? "None" : "Lax")
			.path("/api/auth/naver/callback")
			.maxAge(Duration.ofMinutes(10))
			.build();
		response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE, stateCookie.toString());
		// 2. 프런트엔드가 네이버 authorize 요청에 같은 state를 사용하고 콜백 방문을 차단하지 않게 공개값만 반환합니다.
		return new NaverOAuthConfigResponse(clientId, redirectUri, state);
	}
}
