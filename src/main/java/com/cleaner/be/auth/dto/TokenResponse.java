package com.cleaner.be.auth.dto;

import com.cleaner.be.auth.Role;

/** 클라이언트 세션에 저장할 로그인 결과입니다. 기존 소셜 회원은 email이 null일 수 있고 Refresh Token은 HTTP 전용 쿠키로 전달합니다. */
public record TokenResponse(
	String accessToken,
	String tokenType,
	long accessTokenExpiresIn,
	String email,
	String name,
	Role role
) {
}
