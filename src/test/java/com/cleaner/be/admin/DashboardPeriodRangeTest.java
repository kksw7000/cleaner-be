package com.cleaner.be.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** 고정된 한국 날짜를 사용해 기간 경계와 빈 그래프 축 생성을 검증합니다. */
class DashboardPeriodRangeTest {
	/** 주·월·분기·연도 범위가 시작 포함·다음 날 제외로 계산되는지 확인합니다. */
	@Test
	void createsLocalDateRangesAndCompleteBucketAxes() {
		LocalDate today = LocalDate.of(2024, 3, 31);

		DashboardPeriodRange week = DashboardPeriodRange.from(today, DashboardPeriod.WEEK);
		assertThat(week.startInclusive()).isEqualTo(today.minusDays(6).atStartOfDay());
		assertThat(week.endExclusive()).isEqualTo(today.plusDays(1).atStartOfDay());
		assertThat(week.bucketStarts()).hasSize(7).first().isEqualTo(today.minusDays(6).atStartOfDay());

		DashboardPeriodRange month = DashboardPeriodRange.from(today, DashboardPeriod.MONTH);
		assertThat(month.startInclusive()).isEqualTo(LocalDate.of(2024, 2, 29).atStartOfDay());
		assertThat(month.bucketStarts()).hasSize(32);

		DashboardPeriodRange quarter = DashboardPeriodRange.from(today, DashboardPeriod.QUARTER);
		assertThat(quarter.startInclusive()).isEqualTo(LocalDate.of(2023, 12, 31).atStartOfDay());
		assertThat(quarter.bucketStarts()).first().isEqualTo(LocalDate.of(2023, 12, 25).atStartOfDay());
		assertThat(quarter.bucketStarts()).last().isEqualTo(LocalDate.of(2024, 3, 25).atStartOfDay());

		DashboardPeriodRange year = DashboardPeriodRange.from(today, DashboardPeriod.YEAR);
		assertThat(year.startInclusive()).isEqualTo(LocalDate.of(2023, 4, 1).atStartOfDay());
		assertThat(year.bucketStarts()).hasSize(12).first().isEqualTo(LocalDate.of(2023, 4, 1).atStartOfDay());
	}
}
