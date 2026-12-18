package com.cleaner.be.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.cleaner.be.reservation.dto.ReservationCreateRequest;

import jakarta.validation.Validation;

/** 구형 예약 요청의 호환성과 신규 구조화 주소의 필수 검증을 확인합니다. */
class ReservationCreateRequestValidationTest {

	@Test
	void legacyRequestWithoutStructuredFieldsRemainsValid() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var validator = factory.getValidator();
			var request = new ReservationCreateRequest(List.of(ServiceCategory.MATTRESS),
				LocalDateTime.of(2026, 12, 25, 10, 0), "기존 주소", "예약자", "01012345678", null);

			assertThat(validator.validate(request)).isEmpty();
		}
	}

	@Test
	void structuredRequestAllowsMaximumCombinedAddressAndFalseParking() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var validator = factory.getValidator();
			String roadAddress = "r".repeat(255);
			String detailAddress = "d".repeat(255);
			String address = roadAddress + " " + detailAddress;
			var request = new ReservationCreateRequest(List.of(ServiceCategory.MATTRESS),
				LocalDateTime.of(2026, 12, 25, 10, 0), address, "예약자", "01012345678",
				null, "04524", roadAddress, null, detailAddress, false);

			assertThat(address).hasSize(511);
			assertThat(validator.validate(request)).isEmpty();
		}
	}

	@Test
	void partiallySuppliedStructuredAddressIsRejected() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var validator = factory.getValidator();
			var request = new ReservationCreateRequest(List.of(ServiceCategory.MATTRESS),
				LocalDateTime.of(2026, 12, 25, 10, 0), "주소", "예약자", "01012345678",
				null, "04524", null, null, null, null);

			assertThat(validator.validate(request)).isNotEmpty();
		}
	}
}
