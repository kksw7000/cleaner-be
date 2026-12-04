package com.cleaner.be.reservation;

import java.time.LocalDate;
import java.time.LocalTime;

import jakarta.validation.constraints.NotNull;

/** 관리자 슬롯 잠금 API에서 날짜와 허용 시간대만 받습니다. */
public record ReservationSlotLockRequest(@NotNull LocalDate date, @NotNull LocalTime time) { }
