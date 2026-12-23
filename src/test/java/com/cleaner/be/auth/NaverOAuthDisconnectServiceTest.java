package com.cleaner.be.auth;

import static org.junit.jupiter.api.Assertions.assertThrows;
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

class NaverOAuthDisconnectServiceTest {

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
		verify(authService, never()).withdraw(org.mockito.ArgumentMatchers.anyLong());
	}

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
		}).when(authService).withdraw(1L);
		NaverOAuthDisconnectService service =
			new NaverOAuthDisconnectService(authService, tokenVerifier, attemptService);

		assertThrows(DataIntegrityViolationException.class, () -> service.disconnect(1L, token));
		service.disconnect(1L, null);

		InOrder order = inOrder(attemptService, tokenVerifier, authService);
		order.verify(attemptService).prepare(1L, "provider-id", tokenHash);
		order.verify(tokenVerifier).revokeAccessToken(token);
		order.verify(attemptService).markProviderRevoked(1L, "provider-id", tokenHash);
		order.verify(authService).withdraw(1L);
		order.verify(authService).withdraw(1L);
		verify(tokenVerifier, times(1)).verify(token);
		verify(tokenVerifier, times(1)).revokeAccessToken(token);
	}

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
		verify(authService).withdraw(1L);
	}
}
