package com.cleaner.be.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Service;

/** Verifies Naver token ownership and coordinates resumable external revocation with member deletion. */
@Service
public class NaverOAuthDisconnectService {

	private final AuthService authService;
	private final NaverOAuthTokenVerifier tokenVerifier;
	private final OAuthDisconnectAttemptService attemptService;

	/** Injects member lookup/deletion, Naver token verification, and the short-lived attempt transactions. */
	public NaverOAuthDisconnectService(AuthService authService, NaverOAuthTokenVerifier tokenVerifier,
		OAuthDisconnectAttemptService attemptService) {
		this.authService = authService;
		this.tokenVerifier = tokenVerifier;
		this.attemptService = attemptService;
	}

	/** Verifies token ownership, persists each revoke transition, and delegates deletion to a locked final transaction. */
	public void disconnect(Long memberId, String accessToken) {
		if (memberId == null) {
			throw new InvalidCredentialsException();
		}

		Member member = authService.getMember(memberId);
		String providerUserId = member.getOauthProviderUserId();
		if (!"naver".equals(member.getOauthProvider()) || providerUserId == null || providerUserId.isBlank()) {
			throw new InvalidCredentialsException();
		}

		Optional<OAuthDisconnectAttempt> existing = attemptService.findByMemberId(memberId);
		String expectedAttemptTokenHash = existing.isPresent()
			? resumeAttempt(existing.get(), memberId, providerUserId, accessToken)
			: startAttempt(memberId, providerUserId, accessToken);
		attemptService.withdrawIfProviderRevoked(memberId, providerUserId, expectedAttemptTokenHash);
	}

	/** Verifies or resumes an existing attempt and returns its fingerprint for the locked delete check. */
	private String resumeAttempt(OAuthDisconnectAttempt attempt, Long memberId, String providerUserId, String accessToken) {
		if (!attempt.matchesProviderUserId(providerUserId)) {
			throw new InvalidCredentialsException();
		}
		if (accessToken == null || accessToken.isBlank()) {
			if (!attempt.isProviderRevoked()) {
				throw new InvalidCredentialsException();
			}
			return attempt.getAccessTokenHash();
		}

		String accessTokenHash = hashAccessToken(accessToken);
		if (attempt.matches(providerUserId, accessTokenHash)) {
			if (!attempt.isProviderRevoked()) {
				revokeAndMark(memberId, providerUserId, accessToken, accessTokenHash);
			}
			return accessTokenHash;
		}

		verifyTokenOwner(accessToken, providerUserId);
		if (attempt.isProviderRevoked()) {
			attemptService.prepareProviderRetry(memberId, providerUserId, accessTokenHash);
		} else {
			attemptService.replacePendingToken(memberId, providerUserId, accessTokenHash);
		}
		revokeAndMark(memberId, providerUserId, accessToken, accessTokenHash);
		return accessTokenHash;
	}

	/** Creates an attempt only after validating the token owner, then revokes and records that exact token. */
	private String startAttempt(Long memberId, String providerUserId, String accessToken) {
		String accessTokenHash = hashAccessToken(accessToken);
		verifyTokenOwner(accessToken, providerUserId);
		attemptService.prepare(memberId, providerUserId, accessTokenHash);
		revokeAndMark(memberId, providerUserId, accessToken, accessTokenHash);
		return accessTokenHash;
	}

	/** Confirms that the external token belongs to the authenticated member before any attempt is changed. */
	private void verifyTokenOwner(String accessToken, String providerUserId) {
		OAuthUserInfo userInfo = tokenVerifier.verify(accessToken);
		if (!providerUserId.equals(userInfo.providerUserId())) {
			throw new InvalidCredentialsException();
		}
	}

	/** Performs the network revoke and persists completion in a separate transaction for recoverability. */
	private void revokeAndMark(Long memberId, String providerUserId, String accessToken, String accessTokenHash) {
		tokenVerifier.revokeAccessToken(accessToken);
		attemptService.markProviderRevoked(memberId, providerUserId, accessTokenHash);
	}

	/** Creates a stable, non-reversible fingerprint for matching retries without persisting the provider token. */
	private String hashAccessToken(String accessToken) {
		if (accessToken == null || accessToken.isBlank()) {
			throw new InvalidCredentialsException();
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(accessToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}
}
