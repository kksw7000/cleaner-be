package com.cleaner.be.admin;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.cleaner.be.reservation.ReservationStatus;

/** 선택한 기간의 생성 기준 집계와 빈 구간을 포함한 그래프 데이터를 반환합니다. */
public record AdminDashboardPeriodResponse(DashboardPeriod period, String periodLabel, String timeZone,
	LocalDateTime startInclusive, LocalDateTime endExclusive, long members, long membersWithoutCreatedAt,
	long boards, long reservations, Map<ReservationStatus, Long> reservationsByStatus, List<AdminDashboardBucket> buckets) {
}
