package com.cleaner.be.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 대시보드의 여러 집계 쿼리가 하나의 읽기 스냅샷을 사용하도록 선언을 검증합니다. */
class AdminDashboardTransactionTest {

	/** 조회 전용 설정과 반복 읽기 격리 수준이 함께 유지되는지 확인합니다. */
	@Test
	void dashboardUsesReadOnlyRepeatableReadTransaction() throws NoSuchMethodException {
		Method method = AdminDashboardService.class.getMethod("getDashboard", DashboardPeriod.class);
		Transactional transaction = method.getAnnotation(Transactional.class);

		assertThat(transaction).isNotNull();
		assertThat(transaction.readOnly()).isTrue();
		assertThat(transaction.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
	}
}
