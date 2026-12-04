package com.cleaner.be.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.cleaner.be.reservation.ServiceCategory;

/** 서비스 생성·수정 요청으로 필수 텍스트와 음수가 아닌 가격을 검증합니다. */
public record ServiceRequest(@NotBlank @Size(max = 100) String name, @NotNull ServiceCategory category,
	@NotBlank String description, @Min(0) long price, @NotBlank @Size(max = 100) String imageId) {
}
