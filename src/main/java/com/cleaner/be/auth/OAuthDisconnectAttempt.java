package com.cleaner.be.auth;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "oauth_disconnect_attempts")
public class OAuthDisconnectAttempt {

	@Id
	@Column(name = "member_id")
	private Long memberId;

	@Column(name = "provider_user_id", nullable = false, length = 100)
	private String providerUserId;

	@Column(name = "access_token_hash", nullable = false, length = 64)
	private String accessTokenHash;

	@Column(name = "provider_revoked", nullable = false)
	private boolean providerRevoked;

	protected OAuthDisconnectAttempt() {
	}

	public OAuthDisconnectAttempt(Long memberId, String providerUserId, String accessTokenHash) {
		this.memberId = memberId;
		this.providerUserId = providerUserId;
		this.accessTokenHash = accessTokenHash;
		this.providerRevoked = false;
	}

	public boolean matches(String expectedProviderUserId, String expectedAccessTokenHash) {
		return Objects.equals(providerUserId, expectedProviderUserId)
			&& Objects.equals(accessTokenHash, expectedAccessTokenHash);
	}

	public boolean matchesProviderUserId(String expectedProviderUserId) {
		return Objects.equals(providerUserId, expectedProviderUserId);
	}

	public void markProviderRevoked() {
		this.providerRevoked = true;
	}

	public void prepareProviderRetry(String newAccessTokenHash) {
		this.accessTokenHash = newAccessTokenHash;
		this.providerRevoked = false;
	}

	public boolean isProviderRevoked() {
		return providerRevoked;
	}
}
