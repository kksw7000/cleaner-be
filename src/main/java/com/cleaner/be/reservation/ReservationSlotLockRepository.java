package com.cleaner.be.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

/** 관리자 슬롯 잠금과 월별 가용성 조회를 제공합니다. */
public interface ReservationSlotLockRepository extends JpaRepository<ReservationSlotLock, Long> {
	List<ReservationSlotLock> findByScheduledDateBetween(LocalDate startDate, LocalDate endDate);
	boolean existsByScheduledDateAndScheduledTime(LocalDate scheduledDate, LocalTime scheduledTime);
	void deleteByScheduledDateAndScheduledTime(LocalDate scheduledDate, LocalTime scheduledTime);
}
