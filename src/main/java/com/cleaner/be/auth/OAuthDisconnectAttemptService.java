package com.cleaner.be.auth;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates each persisted Naver revocation step in its own short database transaction. */
@Service
public class OAuthDisconnectAttemptService {

	private final OAuthDisconnectAttemptRepository repository;
	private final AuthService authService;

	/** Injects the attempt repository and transactional member deletion service. */
	public OAuthDisconnectAttemptService(OAuthDisconnectAttemptRepository repository, AuthService authService) {
		this.repository = repository;
		this.authService = authService;
	}

	/** Reads the current attempt without locking while provider verification or network work is performed. */
	@Transactional(readOnly = true)
	public Optional<OAuthDisconnectAttempt> findByMemberId(Long memberId) {
		return repository.findById(memberId);
	}

	/** Commits a verified token fingerprint before the external revoke call so failures remain retryable. */
	@Transactional
	public void prepare(Long memberId, String providerUserId, String accessTokenHash) {
		Optional<OAuthDisconnectAttempt> existing = repository.findByMemberIdForUpdate(memberId);
		if (existing.isPresent()) {
			requireMatchingAttempt(existing.get(), providerUserId, accessTokenHash);
			return;
		}
		repository.save(new OAuthDisconnectAttempt(memberId, providerUserId, accessTokenHash));
	}

	/** Persists a new verified token fingerprint before revoking a token after a completed earlier attempt. */
	@Transactional
	public void prepareProviderRetry(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findByMemberIdForUpdate(memberId)
			.orElseThrow(() -> new IllegalStateException("OAuth disconnect attempt was not prepared"));
		if (!attempt.matchesProviderUserId(providerUserId) || !attempt.isProviderRevoked()) {
			throw new InvalidCredentialsException();
		}
		attempt.prepareProviderRetry(accessTokenHash);
	}

	/** Replaces a pending attempt's fingerprint only after its caller verified the new token's provider owner. */
	@Transactional
	public void replacePendingToken(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findByMemberIdForUpdate(memberId)
			.orElseThrow(() -> new IllegalStateException("OAuth disconnect attempt was not prepared"));
		if (!attempt.matchesProviderUserId(providerUserId) || attempt.isProviderRevoked()) {
			throw new InvalidCredentialsException();
		}
		attempt.replacePendingAccessTokenHash(accessTokenHash);
	}

	/** Commits the revoke-complete marker separately so a later member-delete rollback can resume safely. */
	@Transactional
	public void markProviderRevoked(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findByMemberIdForUpdate(memberId)
			.orElseThrow(() -> new IllegalStateException("OAuth disconnect attempt was not prepared"));
		requireMatchingAttempt(attempt, providerUserId, accessTokenHash);
		attempt.markProviderRevoked();
	}

	/** Locks and revalidates the exact completed attempt before deleting its member in the same transaction. */
	@Transactional
	public void withdrawIfProviderRevoked(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findByMemberIdForUpdate(memberId)
			.orElseThrow(InvalidCredentialsException::new);
		if (!attempt.matches(providerUserId, accessTokenHash) || !attempt.isProviderRevoked()) {
			throw new InvalidCredentialsException();
		}
		authService.withdraw(memberId);
	}

	/** Rejects an existing attempt unless both its provider owner and token fingerprint match. */
	private void requireMatchingAttempt(OAuthDisconnectAttempt attempt, String providerUserId, String accessTokenHash) {
		if (!attempt.matches(providerUserId, accessTokenHash)) {
			throw new InvalidCredentialsException();
		}
	}
}
