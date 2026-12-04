package com.cleaner.be.reservation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 단일 guard row의 비관적 잠금으로 예약과 잠금 변경의 경합을 막습니다. */
public interface ReservationSlotGuardRepository extends JpaRepository<ReservationSlotGuard, Long> {
	@Query(value = "select id from reservation_slot_guards where id = :id for update", nativeQuery = true)
	Long lockGuard(@Param("id") Long id);
}
