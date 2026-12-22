package com.cleaner.be.auth;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

/** 제공자와 불변 사용자 ID의 조합으로 소셜 계정 연결을 조회합니다. */
public interface OAuthIdentityRepository extends JpaRepository<OAuthIdentity, Long> {

	/** 로그인 시 이메일을 사용하지 않고 이미 연결된 제공자 계정을 찾습니다. */
	Optional<OAuthIdentity> findByProviderAndProviderUserId(String provider, String providerUserId);
}
