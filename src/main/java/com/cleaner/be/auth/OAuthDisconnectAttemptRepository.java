package com.cleaner.be.auth;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 네이버 연결 해제 시도 저장소이며 완료·상태 전환 단계에서 회원별 행 잠금을 제공합니다. */
public interface OAuthDisconnectAttemptRepository extends JpaRepository<OAuthDisconnectAttempt, Long> {

	/** 같은 회원의 상태 변경과 삭제 재개를 직렬화하기 위해 해당 시도 행을 쓰기 잠금으로 조회합니다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select attempt from OAuthDisconnectAttempt attempt where attempt.memberId = :memberId")
	Optional<OAuthDisconnectAttempt> findByMemberIdForUpdate(@Param("memberId") Long memberId);
}
