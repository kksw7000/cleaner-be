package com.cleaner.be.admin;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/** 한국 날짜 기준의 포함 시작·제외 종료 범위와 시계열 축을 생성합니다. */
public record DashboardPeriodRange(DashboardPeriod period, LocalDateTime startInclusive, LocalDateTime endExclusive) {
	/** 고정 가능한 기준 날짜로 기간 범위를 계산해 날짜 경계 테스트가 현재 시각에 의존하지 않게 합니다. */
	public static DashboardPeriodRange from(LocalDate today, DashboardPeriod period) {
		LocalDate startDate = switch (period) {
			case WEEK -> today.minusDays(6);
			case MONTH -> today.minusMonths(1);
			case QUARTER -> today.minusMonths(3);
			case YEAR -> today.withDayOfMonth(1).minusMonths(11);
		};
		return new DashboardPeriodRange(period, startDate.atStartOfDay(), today.plusDays(1).atStartOfDay());
	}

	/** 시작 범위와 겹치는 모든 일·월·주 축 구간을 생성해 빈 기간도 0으로 응답하게 합니다. */
	public List<LocalDateTime> bucketStarts() {
		LocalDate startDate = startInclusive.toLocalDate();
		LocalDate endDate = endExclusive.toLocalDate();
		LocalDate cursor = switch (period) {
			case WEEK, MONTH -> startDate;
			case QUARTER -> startDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			case YEAR -> startDate.withDayOfMonth(1);
		};
		List<LocalDateTime> starts = new ArrayList<>();
		while (cursor.isBefore(endDate)) {
			starts.add(cursor.atStartOfDay());
			cursor = switch (period) {
				case WEEK, MONTH -> cursor.plusDays(1);
				case QUARTER -> cursor.plusWeeks(1);
				case YEAR -> cursor.plusMonths(1);
			};
		}
		return List.copyOf(starts);
	}
}
