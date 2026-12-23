package com.cleaner.be.auth.dto;

/** 네이버 Authorization Code 요청에 필요한 공개 설정만 브라우저에 제공합니다. */
public record NaverOAuthConfigResponse(String clientId, String redirectUri, String state) {
}
