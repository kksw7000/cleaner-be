package com.cleaner.be.auth;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 한 로그인 세션의 현재 Refresh Token과 폐기 상태를 보관합니다. */
@Entity
@Table(name = "refresh_token_sessions")
public class RefreshTokenSession {

	@Id
	@Column(name = "family_id", nullable = false)
	private UUID familyId;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Column(name = "current_token_hash", nullable = false, length = 64)
	private String currentTokenHash;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	protected RefreshTokenSession() {
	}

	/** 새 로그인 세션의 Refresh Token 해시를 저장해 원문이 DB에 남지 않게 합니다. */
	public RefreshTokenSession(UUID familyId, Long memberId, String currentTokenHash, Instant expiresAt) {
		this.familyId = familyId;
		this.memberId = memberId;
		this.currentTokenHash = currentTokenHash;
		this.expiresAt = expiresAt;
	}

	/** 토큰을 회전해 현재 해시와 세션 만료 시각을 갱신합니다. */
	public void rotate(String nextTokenHash, Instant nextExpiresAt) {
		this.currentTokenHash = nextTokenHash;
		this.expiresAt = nextExpiresAt;
	}

	/** 이 로그인 세션의 추가 갱신을 차단합니다. */
	public void revoke(Instant revokedAt) {
		this.revokedAt = revokedAt;
	}

	public UUID getFamilyId() {
		return familyId;
	}

	public Long getMemberId() {
		return memberId;
	}

	public String getCurrentTokenHash() {
		return currentTokenHash;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}
}
