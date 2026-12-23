package com.cleaner.be.admin.dto;

import java.time.LocalDateTime;

import com.cleaner.be.auth.Role;

/** 관리자 회원 조회와 정지 상태 변경 응답으로 사용하며, 이메일 미동의 소셜 계정은 email 없이 반환합니다. */
public record AdminMemberResponse(
	Long id,
	String email,
	String name,
	String phoneNumber,
	Role role,
	boolean suspended,
	String oauthProvider,
	LocalDateTime createdAt
) {
}
