package com.cleaner.be.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 네이버 콜백에서 받은 재사용 가능성이 없는 Authorization Code와 CSRF 검증값을 받습니다. */
public record NaverOAuthCallbackRequest(@NotBlank String code, @NotBlank String state) {
}
