package com.cleaner.be.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 제공자별 불변 사용자 ID를 회원과 분리해 여러 소셜 계정을 안전하게 식별합니다. */
@Entity
@Table(name = "oauth_identities", uniqueConstraints = {
	@UniqueConstraint(name = "uk_oauth_identities_provider_subject", columnNames = {"provider", "provider_user_id"}),
	@UniqueConstraint(name = "uk_oauth_identities_member_provider", columnNames = {"member_id", "provider"})
})
public class OAuthIdentity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false)
	private Member member;

	@Column(nullable = false, length = 30)
	private String provider;

	@Column(name = "provider_user_id", nullable = false, length = 100)
	private String providerUserId;

	protected OAuthIdentity() {
	}

	/** 검증된 제공자 ID를 회원과 연결해 이후 로그인을 이메일과 무관하게 처리합니다. */
	public OAuthIdentity(Member member, String provider, String providerUserId) {
		this.member = member;
		this.provider = provider;
		this.providerUserId = providerUserId;
	}

	/** 이 제공자 ID에 연결된 회원을 반환합니다. */
	public Member getMember() {
		return member;
	}
}
