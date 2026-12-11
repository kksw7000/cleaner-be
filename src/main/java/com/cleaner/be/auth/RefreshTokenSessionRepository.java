package com.cleaner.be.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

/** Refresh Token 세션을 잠금·저장하고 만료된 세션을 정리합니다. */
@Repository
public interface RefreshTokenSessionRepository extends JpaRepository<RefreshTokenSession, UUID> {

	/** 세션이 만료·폐기되지 않았고 Access Token의 회원과 일치하는지 확인합니다. */
	boolean existsByFamilyIdAndMemberIdAndRevokedAtIsNullAndExpiresAtAfter(
		UUID familyId, Long memberId, Instant expiresAt);

	/** 동시 갱신이 같은 세션 상태를 바꾸지 못하도록 행 잠금을 획득합니다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select session from RefreshTokenSession session where session.familyId = :familyId")
	Optional<RefreshTokenSession> findByFamilyIdForUpdate(@Param("familyId") UUID familyId);

	/** 새 세션을 만들 때 만료된 세션 행을 정리합니다. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from RefreshTokenSession session where session.expiresAt < :cutoff")
	int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
