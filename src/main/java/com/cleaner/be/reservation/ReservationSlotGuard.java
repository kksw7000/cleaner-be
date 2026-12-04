package com.cleaner.be.reservation;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 예약 생성과 관리자 잠금을 같은 데이터베이스 잠금으로 직렬화합니다. */
@Entity
@Table(name = "reservation_slot_guards")
public class ReservationSlotGuard {
	@Id
	private Long id;

	protected ReservationSlotGuard() { }

	public ReservationSlotGuard(Long id) { this.id = id; }
}
