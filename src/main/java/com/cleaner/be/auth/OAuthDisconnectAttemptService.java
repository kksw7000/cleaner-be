package com.cleaner.be.auth;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OAuthDisconnectAttemptService {

	private final OAuthDisconnectAttemptRepository repository;

	public OAuthDisconnectAttemptService(OAuthDisconnectAttemptRepository repository) {
		this.repository = repository;
	}

	@Transactional(readOnly = true)
	public Optional<OAuthDisconnectAttempt> findByMemberId(Long memberId) {
		return repository.findById(memberId);
	}

	@Transactional
	public void prepare(Long memberId, String providerUserId, String accessTokenHash) {
		Optional<OAuthDisconnectAttempt> existing = repository.findById(memberId);
		if (existing.isPresent()) {
			requireMatchingAttempt(existing.get(), providerUserId, accessTokenHash);
			return;
		}
		repository.save(new OAuthDisconnectAttempt(memberId, providerUserId, accessTokenHash));
	}

	@Transactional
	public void prepareProviderRetry(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findById(memberId)
			.orElseThrow(() -> new IllegalStateException("OAuth disconnect attempt was not prepared"));
		if (!attempt.matchesProviderUserId(providerUserId) || !attempt.isProviderRevoked()) {
			throw new InvalidCredentialsException();
		}
		attempt.prepareProviderRetry(accessTokenHash);
	}

	@Transactional
	public void markProviderRevoked(Long memberId, String providerUserId, String accessTokenHash) {
		OAuthDisconnectAttempt attempt = repository.findById(memberId)
			.orElseThrow(IllegalStateException::new);
		requireMatchingAttempt(attempt, providerUserId, accessTokenHash);
		attempt.markProviderRevoked();
	}

	private void requireMatchingAttempt(OAuthDisconnectAttempt attempt, String providerUserId, String accessTokenHash) {
		if (!attempt.matches(providerUserId, accessTokenHash)) {
			throw new InvalidCredentialsException();
		}
	}
}
