package com.cleaner.be.auth;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** OAuth 인가·콜백 실패를 상세 예외 없이 고정된 프런트 콜백으로 전달합니다. */
@Component
public class OAuth2LoginFailureHandler implements AuthenticationFailureHandler {

	private final String frontendCallbackUrl;

	public OAuth2LoginFailureHandler(
		@Value("${app.oauth.kakao.frontend-callback-url}") String frontendCallbackUrl) {
		this.frontendCallbackUrl = frontendCallbackUrl;
	}

	/** OAuth 인증에 실패하면 임시 세션을 제거하고 프런트에 일반화된 오류 코드만 전달합니다. */
	@Override
	public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
		AuthenticationException exception) throws IOException, ServletException {
		if (request.getSession(false) != null) {
			request.getSession(false).invalidate();
		}
		response.sendRedirect(frontendCallbackUrl + "#error=kakao_login_failed");
	}
}
