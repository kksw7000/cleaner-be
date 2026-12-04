package com.cleaner.be.admin;

import java.util.Map;

import com.cleaner.be.reservation.ReservationStatus;

/** 대시보드에 표시할 실제 도메인별 건수와 예약 상태별 집계입니다. */
public record AdminDashboardResponse(long members, long services, long boards, long reservations,
	Map<ReservationStatus, Long> reservationsByStatus, AdminDashboardPeriodResponse periodStatistics) {
}
