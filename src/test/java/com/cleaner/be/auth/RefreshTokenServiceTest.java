package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.cleaner.be.auth.dto.SignupRequest;
import com.cleaner.be.auth.dto.SignupResponse;

/** Refresh Token 회전·재사용 감지·로그아웃 폐기를 검증합니다. */
@SpringBootTest
@Transactional
class RefreshTokenServiceTest {

	@Autowired
	private AuthService authService;

	@Autowired
	private RefreshTokenService refreshTokenService;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private RefreshTokenSessionRepository sessionRepository;

	@Autowired
	private EntityManager entityManager;

	/** 회전된 이전 토큰의 재사용은 세션 전체를 폐기합니다. */
	@Test
	void reusedRefreshTokenRevokesItsTokenFamily() {
		// 준비: 회원과 첫 Refresh Token을 만들어 회전 전후 토큰을 확보합니다.
		SignupResponse signup = authService.signup(
			new SignupRequest("rotation@example.com", "Password!1", "회전 사용자", "010-5555-1212"));
		Member member = authService.getMember(signup.id());
		IssuedTokens original = refreshTokenService.issueTokens(member);

		// 실행: 현재 토큰을 한 번 회전시킨 뒤 이전 토큰을 다시 제출합니다.
		IssuedTokens rotated = refreshTokenService.rotate(original.refreshToken()).orElseThrow();

		// 검증: 재사용 감지로 세션 전체가 폐기되어 새 토큰도 갱신할 수 없습니다.
		assertThat(refreshTokenService.rotate(original.refreshToken())).isEmpty();
		assertThat(refreshTokenService.rotate(rotated.refreshToken())).isEmpty();
	}

	/** 로그아웃은 서버 세션을 폐기해 보유 중인 Refresh Token의 갱신도 차단합니다. */
	@Test
	void logoutRevokesRefreshTokenSession() {
		// 준비: 활성 세션과 Refresh Token을 발급합니다.
		SignupResponse signup = authService.signup(
			new SignupRequest("logout-refresh@example.com", "Password!1", "로그아웃 사용자", "010-5555-3434"));
		IssuedTokens issued = refreshTokenService.issueTokens(authService.getMember(signup.id()));

		// 실행: 로그아웃 처리와 동일하게 서버 세션을 폐기합니다.
		refreshTokenService.revoke(issued.refreshToken());

		// 검증: 폐기된 세션으로는 Refresh Token 회전이 불가능합니다.
		assertThat(refreshTokenService.rotate(issued.refreshToken())).isEmpty();
	}

	/** 로그아웃 후에는 이미 발급된 Access Token도 서버에서 차단합니다. */
	@Test
	void logoutRevokesExistingAccessToken() {
		// 준비: 활성 세션의 Access Token과 서버 검증용 세션 식별자를 확보합니다.
		SignupResponse signup = authService.signup(
			new SignupRequest("logout-access@example.com", "Password!1", "로그아웃 사용자", "010-5555-4545"));
		IssuedTokens issued = refreshTokenService.issueTokens(authService.getMember(signup.id()));
		String accessToken = issued.accessTokenResponse().accessToken();
		AccessTokenIdentity identity = jwtTokenProvider.getAccessTokenIdentity(accessToken).orElseThrow();

		// 실행: 세션 폐기 전에는 Access Token이 활성 상태인지 확인합니다.
		assertThat(refreshTokenService.isAccessTokenSessionActive(identity)).isTrue();
		refreshTokenService.revoke(issued.refreshToken());

		// 검증: 로그아웃 이후에는 동일한 Access Token도 서버에서 무효화됩니다.
		assertThat(refreshTokenService.isAccessTokenSessionActive(identity)).isFalse();
	}

	/** DB에는 토큰 원문이 아닌 SHA-256 해시가 저장되고 회전 때 해시도 교체되는지 확인합니다. */
	@Test
	void storesOnlyRefreshTokenHashAndReplacesItOnRotation() {
		SignupResponse signup = authService.signup(
			new SignupRequest("hash-refresh@example.com", "Password!1", "해시 사용자", "010-5555-7878"));
		IssuedTokens original = refreshTokenService.issueTokens(authService.getMember(signup.id()));
		RefreshTokenIdentity identity = jwtTokenProvider.getRefreshTokenIdentity(original.refreshToken()).orElseThrow();
		RefreshTokenSession initialSession = sessionRepository.findById(identity.familyId()).orElseThrow();
		String originalHash = initialSession.getCurrentTokenHash();

		assertThat(originalHash).hasSize(64).isNotEqualTo(original.refreshToken());

		IssuedTokens rotated = refreshTokenService.rotate(original.refreshToken()).orElseThrow();
		RefreshTokenSession rotatedSession = sessionRepository.findById(identity.familyId()).orElseThrow();

		assertThat(rotatedSession.getCurrentTokenHash()).hasSize(64).isNotEqualTo(originalHash)
			.isNotEqualTo(rotated.refreshToken());
	}

	/** 만료 세션만 삭제하고 만료 시각이 연장된 세션은 유지합니다. */
	@Test
	void cleanupDeletesOnlySessionsExpiredBeforeCutoff() {
		// 준비: 같은 회원의 만료 세션과, cleanup 직전에 만료 시각이 연장된 세션을 저장합니다.
		SignupResponse signup = authService.signup(
			new SignupRequest("session-cleanup@example.com", "Password!1", "세션 사용자", "010-5555-6565"));
		Instant cutoff = Instant.now();
		UUID expiredFamilyId = UUID.randomUUID();
		UUID extendedFamilyId = UUID.randomUUID();
		sessionRepository.save(new RefreshTokenSession(expiredFamilyId, signup.id(), "a".repeat(64),
			cutoff.minusSeconds(60)));
		RefreshTokenSession extendedSession = new RefreshTokenSession(extendedFamilyId, signup.id(), "b".repeat(64),
			cutoff.minusSeconds(60));
		extendedSession.rotate("c".repeat(64), cutoff.plusSeconds(120));
		sessionRepository.saveAndFlush(extendedSession);

		// 실행: 기준 시각보다 만료 시각이 앞선 행만 조건부 DELETE로 제거합니다.
		int deletedCount = sessionRepository.deleteExpiredBefore(cutoff);
		entityManager.clear();

		// 검증: 이미 만료된 행은 삭제되고, 만료가 연장된 세션은 유지됩니다.
		assertThat(deletedCount).isEqualTo(1);
		assertThat(sessionRepository.findById(expiredFamilyId)).isEmpty();
		assertThat(sessionRepository.findById(extendedFamilyId)).isPresent();
	}
}
