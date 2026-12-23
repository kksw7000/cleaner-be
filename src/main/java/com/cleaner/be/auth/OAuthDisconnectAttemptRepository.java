package com.cleaner.be.auth;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthDisconnectAttemptRepository extends JpaRepository<OAuthDisconnectAttempt, Long> {
}
