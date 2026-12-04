package com.cleaner.be.reservation;

import java.time.LocalTime;

/** 달력에 예약 여부와 관리자 잠금 여부를 각각 표시합니다. */
public record ReservationTimeSlotResponse(LocalTime time, boolean available, boolean locked, boolean reserved) { }
