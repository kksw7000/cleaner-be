package com.cleaner.be.auth;

import java.util.UUID;

/** 서명 검증된 Refresh Token의 서버 세션 및 토큰 식별자입니다. */
public record RefreshTokenIdentity(UUID familyId, UUID tokenId, Long memberId) {
}
