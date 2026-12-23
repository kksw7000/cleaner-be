package com.cleaner.be.auth;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 회원별 네이버 폐기 시도와 재시도에 필요한 비밀 없는 상태를 보관합니다. */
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

	/** JPA가 저장 시 복원에 사용하는 기본 생성자입니다. */
	protected OAuthDisconnectAttempt() {
	}

	/** 새 미완료 시도를 만들며 원문 토큰 대신 사용자 ID와 토큰 해시만 기록합니다. */
	public OAuthDisconnectAttempt(Long memberId, String providerUserId, String accessTokenHash) {
		this.memberId = memberId;
		this.providerUserId = providerUserId;
		this.accessTokenHash = accessTokenHash;
		this.providerRevoked = false;
	}

	/** 재시도 요청의 제공자 사용자 ID와 토큰 해시가 저장된 시도와 모두 같은지 확인합니다. */
	public boolean matches(String expectedProviderUserId, String expectedAccessTokenHash) {
		return Objects.equals(providerUserId, expectedProviderUserId)
			&& Objects.equals(accessTokenHash, expectedAccessTokenHash);
	}

	/** 인증 회원의 제공자 ID가 저장된 시도 소유자와 같은지 확인합니다. */
	public boolean matchesProviderUserId(String expectedProviderUserId) {
		return Objects.equals(providerUserId, expectedProviderUserId);
	}

	/** 네이버 폐기가 성공한 뒤 완료 상태를 표시합니다. */
	public void markProviderRevoked() {
		this.providerRevoked = true;
	}

	/** 재인증된 토큰의 소유자가 확인된 경우 새 해시로 폐기 단계를 다시 시작합니다. */
	public void prepareProviderRetry(String newAccessTokenHash) {
		this.accessTokenHash = newAccessTokenHash;
		this.providerRevoked = false;
	}

	/** 아직 폐기 전인 시도에 검증된 새 토큰의 해시를 설정합니다. */
	public void replacePendingAccessTokenHash(String newAccessTokenHash) {
		this.accessTokenHash = newAccessTokenHash;
	}

	/** 외부 제공자 폐기 완료 여부를 반환합니다. */
	public boolean isProviderRevoked() {
		return providerRevoked;
	}

	/** 재시도 및 완료 트랜잭션에서 시도를 식별할 토큰 해시를 반환합니다. */
	public String getAccessTokenHash() {
		return accessTokenHash;
	}
}
