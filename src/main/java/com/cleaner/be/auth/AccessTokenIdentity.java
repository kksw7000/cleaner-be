package com.cleaner.be.auth;

import java.util.UUID;

/** 서명 검증된 Access Token의 로그인 세션과 회원 식별자입니다. */
public record AccessTokenIdentity(UUID familyId, Long memberId) {
}
