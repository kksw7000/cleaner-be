package com.cleaner.be.mypage.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 마이페이지 프로필 수정 요청값입니다.
 * 입력된 이메일만 가입 때와 같은 형식으로 검증하며, 이메일 미제공 소셜 계정은 기존 null 값을 유지합니다.
 */
public record UpdateMyPageRequest(
	@Email @Size(max = 50) String email,
	@NotBlank @Size(max = 30) String name,
	@NotBlank @Pattern(regexp = "^01[016789]-?\\d{3,4}-?\\d{4}$") String phoneNumber
) {
}
