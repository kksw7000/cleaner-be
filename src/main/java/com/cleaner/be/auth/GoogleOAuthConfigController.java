package com.cleaner.be.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.cleaner.be.auth.dto.GoogleOAuthConfigResponse;

/** Google SDK에 필요한 공개 설정만 제공하고 서버 비밀 정보는 브라우저에 전달하지 않습니다. */
@RestController
@RequestMapping("/api/auth/oauth/google")
public class GoogleOAuthConfigController {

	private final String clientId;

	public GoogleOAuthConfigController(@Value("${google.client-id:}") String clientId) {
		this.clientId = clientId;
	}

	/** 환경에 Client ID가 설정된 경우에만 브라우저 초기화에 필요한 값을 반환합니다. */
	@GetMapping("/client-id")
	public GoogleOAuthConfigResponse googleOAuthClientId() {
		if (clientId.isBlank()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google OAuth is not configured");
		}
		return new GoogleOAuthConfigResponse(clientId);
	}
}
