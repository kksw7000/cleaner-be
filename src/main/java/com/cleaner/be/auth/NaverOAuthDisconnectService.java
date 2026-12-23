package com.cleaner.be.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Service;

@Service
public class NaverOAuthDisconnectService {

	private final AuthService authService;
	private final NaverOAuthTokenVerifier tokenVerifier;
	private final OAuthDisconnectAttemptService attemptService;

	public NaverOAuthDisconnectService(AuthService authService, NaverOAuthTokenVerifier tokenVerifier,
		OAuthDisconnectAttemptService attemptService) {
		this.authService = authService;
		this.tokenVerifier = tokenVerifier;
		this.attemptService = attemptService;
	}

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
		if (existing.isPresent()) {
			OAuthDisconnectAttempt attempt = existing.get();
			if (!attempt.matchesProviderUserId(providerUserId)) {
				throw new InvalidCredentialsException();
			}

			// A completed revocation lets deletion resume without the old cookie; a newer login token starts a new revoke step.
			if (attempt.isProviderRevoked()) {
				if (accessToken != null && !accessToken.isBlank()) {
					String accessTokenHash = hashAccessToken(accessToken);
					if (!attempt.matches(providerUserId, accessTokenHash)) {
						OAuthUserInfo userInfo = tokenVerifier.verify(accessToken);
						if (!providerUserId.equals(userInfo.providerUserId())) {
							throw new InvalidCredentialsException();
						}
						attemptService.prepareProviderRetry(memberId, providerUserId, accessTokenHash);
						tokenVerifier.revokeAccessToken(accessToken);
						attemptService.markProviderRevoked(memberId, providerUserId, accessTokenHash);
					}
				}
			} else {
				if (accessToken == null || accessToken.isBlank()) {
					throw new InvalidCredentialsException();
				}
				String accessTokenHash = hashAccessToken(accessToken);
				if (!attempt.matches(providerUserId, accessTokenHash)) {
					throw new InvalidCredentialsException();
				}
				tokenVerifier.revokeAccessToken(accessToken);
				attemptService.markProviderRevoked(memberId, providerUserId, accessTokenHash);
			}
		} else {
			if (accessToken == null || accessToken.isBlank()) {
				throw new InvalidCredentialsException();
			}
			String accessTokenHash = hashAccessToken(accessToken);
			OAuthUserInfo userInfo = tokenVerifier.verify(accessToken);
			if (!providerUserId.equals(userInfo.providerUserId())) {
				throw new InvalidCredentialsException();
			}
			attemptService.prepare(memberId, providerUserId, accessTokenHash);
			tokenVerifier.revokeAccessToken(accessToken);
			attemptService.markProviderRevoked(memberId, providerUserId, accessTokenHash);
		}

		authService.withdraw(memberId);
	}

	private String hashAccessToken(String accessToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(accessToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}
}
