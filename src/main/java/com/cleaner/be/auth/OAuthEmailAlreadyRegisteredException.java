package com.cleaner.be.auth;

/** 기존 이메일 계정에 소셜 로그인을 자동 연결하지 않도록 가입 충돌을 나타냅니다. */
public class OAuthEmailAlreadyRegisteredException extends RuntimeException {

	public OAuthEmailAlreadyRegisteredException() {
		super("이미 가입된 계정입니다. 기존 로그인 방식으로 로그인해 주세요.");
	}
}
