package com.cleaner.be.reservation;

import java.time.LocalDate;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 관리자가 예약을 막은 날짜·시간 슬롯을 영속화합니다. */
@Entity
@Table(name = "reservation_slot_locks", uniqueConstraints =
	@UniqueConstraint(name = "uk_reservation_slot_locks_date_time", columnNames = {"scheduled_date", "scheduled_time"}))
public class ReservationSlotLock {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "scheduled_date", nullable = false)
	private LocalDate scheduledDate;

	@Column(name = "scheduled_time", nullable = false)
	private LocalTime scheduledTime;

	protected ReservationSlotLock() { }

	public ReservationSlotLock(LocalDate scheduledDate, LocalTime scheduledTime) {
		this.scheduledDate = scheduledDate;
		this.scheduledTime = scheduledTime;
	}

	public LocalDate getScheduledDate() { return scheduledDate; }
	public LocalTime getScheduledTime() { return scheduledTime; }
}
