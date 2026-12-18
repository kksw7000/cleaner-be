package com.cleaner.be.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.cleaner.be.reservation.dto.ReservationCreateRequest;

import jakarta.validation.Validation;

/** 신규 예약 요청에서 주소와 주차 필수 항목을 검증하는지 확인합니다. */
class ReservationCreateRequestValidationTest {

	@Test
	void structuredAddressAndParkingAreRequiredWhenNewFieldsAreUsed() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var validator = factory.getValidator();
			var validRequest = new ReservationCreateRequest(List.of(ServiceCategory.MATTRESS),
				LocalDateTime.of(2026, 12, 25, 10, 0), "서울시 중구 세종대로 110 101동 1001호",
				"예약자", "01012345678", null, "04524", "서울시 중구 세종대로 110",
				"서울시 중구 태평로1가 31", "101동 1001호", false);
			var incompleteRequest = new ReservationCreateRequest(List.of(ServiceCategory.MATTRESS),
				LocalDateTime.of(2026, 12, 25, 10, 0), "주소", "예약자", "01012345678",
				null, null, null, null, null, null);

			assertThat(validator.validate(validRequest)).isEmpty();
			assertThat(validator.validate(incompleteRequest)).isNotEmpty();
		}
	}
}
