package com.cleaner.be.auth;

/** 제공자 설정 누락 또는 외부 OAuth 서비스 장애를 인증 실패와 구분합니다. */
public class OAuthProviderUnavailableException extends RuntimeException {

	public OAuthProviderUnavailableException() {
		super("소셜 로그인을 일시적으로 사용할 수 없습니다.");
	}
}
