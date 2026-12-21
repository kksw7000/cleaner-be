package com.cleaner.be.auth;

/** 구현되지 않은 OAuth 제공자 요청을 일반 서버 오류와 구분합니다. */
public class UnsupportedOAuthProviderException extends RuntimeException {

	public UnsupportedOAuthProviderException() {
		super("지원하지 않는 로그인 제공자입니다.");
	}
}
