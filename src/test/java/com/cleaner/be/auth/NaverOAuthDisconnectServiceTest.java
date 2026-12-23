package com.cleaner.be.auth;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;

/** Verifies token ownership, retry transitions, and the final atomic member-delete gate. */
class NaverOAuthDisconnectServiceTest {

	/** Rejects an access token owned by another Naver account before preparing or executing a revoke. */
	@Test
	void rejectsDisconnectTokenOwnedByAnotherNaverAccount() {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "member-provider-id");
		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.empty());
		when(tokenVerifier.verify("another-users-token"))
			.thenReturn(new OAuthUserInfo("another-provider-id", "other@example.com", "Other"));
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		assertThrows(InvalidCredentialsException.class,
			() -> service.disconnect(1L, "another-users-token"));

		verify(attemptService, never()).prepare(
			org.mockito.ArgumentMatchers.anyLong(),
			org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.anyString());
		verify(tokenVerifier, never()).revokeAccessToken(org.mockito.ArgumentMatchers.anyString());
		verify(attemptService, never()).withdrawIfProviderRevoked(
			org.mockito.ArgumentMatchers.anyLong(),
			org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.anyString());
	}

	/** Confirms a completed provider revoke survives a failed DB delete and resumes without the old cookie. */
	@Test
	void retriesInternalDeletionWithoutRepeatingNaverRevocation() throws Exception {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "provider-id");
		String token = "naver-access-token";
		String tokenHash = HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", tokenHash);
		attempt.markProviderRevoked();

		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.empty()).thenReturn(Optional.of(attempt));
		when(tokenVerifier.verify(token)).thenReturn(new OAuthUserInfo("provider-id", "member@example.com", "Member"));
		AtomicInteger withdrawalCount = new AtomicInteger();
		doAnswer(invocation -> {
			if (withdrawalCount.getAndIncrement() == 0) {
				throw new DataIntegrityViolationException("member is still referenced");
			}
			return null;
		}).when(attemptService).withdrawIfProviderRevoked(1L, "provider-id", tokenHash);
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		assertThrows(DataIntegrityViolationException.class, () -> service.disconnect(1L, token));
		service.disconnect(1L, null);

		InOrder order = inOrder(attemptService, tokenVerifier, authService);
		order.verify(attemptService).prepare(1L, "provider-id", tokenHash);
		order.verify(tokenVerifier).revokeAccessToken(token);
		order.verify(attemptService).markProviderRevoked(1L, "provider-id", tokenHash);
		order.verify(attemptService).withdrawIfProviderRevoked(1L, "provider-id", tokenHash);
		order.verify(attemptService).withdrawIfProviderRevoked(1L, "provider-id", tokenHash);
		verify(tokenVerifier, times(1)).verify(token);
		verify(tokenVerifier, times(1)).revokeAccessToken(token);
	}

	/** Revokes a newly issued token from the same Naver account before completing an older disconnect attempt. */
	@Test
	void revokesNewTokenIssuedAfterReauthenticationBeforeFinishingDisconnect() throws Exception {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "provider-id");
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", "old-token-hash");
		attempt.markProviderRevoked();
		String newToken = "new-naver-access-token";
		String newTokenHash = HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(newToken.getBytes(StandardCharsets.UTF_8)));

		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.of(attempt));
		when(tokenVerifier.verify(newToken))
			.thenReturn(new OAuthUserInfo("provider-id", "member@example.com", "Member"));
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		service.disconnect(1L, newToken);

		verify(attemptService).prepareProviderRetry(1L, "provider-id", newTokenHash);
		verify(tokenVerifier).revokeAccessToken(newToken);
		verify(attemptService).markProviderRevoked(1L, "provider-id", newTokenHash);
		verify(attemptService).withdrawIfProviderRevoked(1L, "provider-id", newTokenHash);
	}

	/** Replaces a pending attempt's token hash only after validating the replacement token's provider identity. */
	@Test
	void resumesPendingRevocationWithANewTokenForTheSameNaverMember() throws Exception {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "provider-id");
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", "old-token-hash");
		String newToken = "replacement-access-token";
		String newTokenHash = HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(newToken.getBytes(StandardCharsets.UTF_8)));

		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.of(attempt));
		when(tokenVerifier.verify(newToken))
			.thenReturn(new OAuthUserInfo("provider-id", "member@example.com", "Member"));
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		service.disconnect(1L, newToken);

		InOrder order = inOrder(tokenVerifier, attemptService, authService);
		order.verify(tokenVerifier).verify(newToken);
		order.verify(attemptService).replacePendingToken(1L, "provider-id", newTokenHash);
		order.verify(tokenVerifier).revokeAccessToken(newToken);
		order.verify(attemptService).markProviderRevoked(1L, "provider-id", newTokenHash);
		order.verify(attemptService).withdrawIfProviderRevoked(1L, "provider-id", newTokenHash);
	}

	/** Keeps a pending attempt unchanged when a replacement token belongs to a different Naver account. */
	@Test
	void doesNotReplacePendingAttemptWithTokenFromAnotherNaverMember() {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "provider-id");
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", "old-token-hash");
		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.of(attempt));
		when(tokenVerifier.verify("another-users-token"))
			.thenReturn(new OAuthUserInfo("another-provider-id", "other@example.com", "Other"));
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		assertThrows(InvalidCredentialsException.class,
			() -> service.disconnect(1L, "another-users-token"));

		verify(attemptService, never()).replacePendingToken(
			org.mockito.ArgumentMatchers.anyLong(),
			org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.anyString());
		verify(tokenVerifier, never()).revokeAccessToken(org.mockito.ArgumentMatchers.anyString());
		verify(attemptService, never()).withdrawIfProviderRevoked(
			org.mockito.ArgumentMatchers.anyLong(),
			org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.anyString());
	}

	/** Retries a pending revoke directly when the original token hash still matches the saved attempt. */
	@Test
	void resumesPendingRevocationWithTheOriginalTokenWithoutReverifyingIt() throws Exception {
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		NaverOAuthTokenVerifier tokenVerifier = org.mockito.Mockito.mock(NaverOAuthTokenVerifier.class);
		OAuthDisconnectAttemptService attemptService = org.mockito.Mockito.mock(OAuthDisconnectAttemptService.class);
		Member member = Member.fromOAuth("member@example.com", "Member", "naver", "provider-id");
		String token = "original-access-token";
		String tokenHash = HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", tokenHash);
		when(authService.getMember(1L)).thenReturn(member);
		when(attemptService.findByMemberId(1L)).thenReturn(Optional.of(attempt));
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		service.disconnect(1L, token);

		verify(tokenVerifier, never()).verify(org.mockito.ArgumentMatchers.anyString());
		verify(tokenVerifier).revokeAccessToken(token);
		verify(attemptService).markProviderRevoked(1L, "provider-id", tokenHash);
		verify(attemptService).withdrawIfProviderRevoked(1L, "provider-id", tokenHash);
	}

	/** Allows deletion only when the locked persisted attempt still matches the completed token fingerprint. */
	@Test
	void withdrawGateRequiresMatchingCompletedAttempt() {
		OAuthDisconnectAttemptRepository repository = org.mockito.Mockito.mock(OAuthDisconnectAttemptRepository.class);
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", "token-hash");
		when(repository.findByMemberIdForUpdate(1L)).thenReturn(Optional.of(attempt));
		OAuthDisconnectAttemptService attemptService = new OAuthDisconnectAttemptService(repository, authService);

		assertThrows(InvalidCredentialsException.class,
			() -> attemptService.withdrawIfProviderRevoked(1L, "provider-id", "token-hash"));

		verify(authService, never()).withdraw(1L);
		attempt.markProviderRevoked();
		assertThrows(InvalidCredentialsException.class,
			() -> attemptService.withdrawIfProviderRevoked(1L, "provider-id", "stale-token-hash"));
		verify(authService, never()).withdraw(1L);
		attemptService.withdrawIfProviderRevoked(1L, "provider-id", "token-hash");
		verify(authService).withdraw(1L);
	}

	/** Replaces only the token fingerprint of a pending attempt after the owner check has passed. */
	@Test
	void pendingAttemptServiceReplacesFingerprintForVerifiedOwner() {
		OAuthDisconnectAttemptRepository repository = org.mockito.Mockito.mock(OAuthDisconnectAttemptRepository.class);
		AuthService authService = org.mockito.Mockito.mock(AuthService.class);
		OAuthDisconnectAttempt attempt = new OAuthDisconnectAttempt(1L, "provider-id", "old-token-hash");
		when(repository.findByMemberIdForUpdate(1L)).thenReturn(Optional.of(attempt));
		OAuthDisconnectAttemptService attemptService = new OAuthDisconnectAttemptService(repository, authService);

		attemptService.replacePendingToken(1L, "provider-id", "new-token-hash");

		assertTrue(attempt.matches("provider-id", "new-token-hash"));
	}
}
