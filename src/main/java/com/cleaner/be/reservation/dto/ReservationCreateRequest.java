package com.cleaner.be.reservation.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.cleaner.be.reservation.ServiceCategory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 회원이 예약할 복수 서비스·일정·방문 정보를 전달하며, 필수 입력을 요청 단계에서 차단합니다. */
public record ReservationCreateRequest(
	@NotEmpty List<@NotNull ServiceCategory> serviceCategories,
	@NotNull LocalDateTime scheduledAt,
	@NotBlank @Size(max = 200) String address,
	@NotBlank @Size(max = 30) String contactName,
	@NotBlank @Size(max = 20) String contactPhone,
	@Size(max = 2000) String requestNote,
	@NotBlank @Size(max = 10) String zonecode,
	@NotBlank @Size(max = 255) String roadAddress,
	@Size(max = 255) String jibunAddress,
	@NotBlank @Size(max = 255) String detailAddress,
	@NotNull Boolean parkingAvailable
) {
	/** 기존 서버 내부 호출의 컴파일 호환성을 유지하며 새 입력 필드는 미지정 상태로 둡니다. */
	public ReservationCreateRequest(List<ServiceCategory> serviceCategories, LocalDateTime scheduledAt, String address,
		String contactName, String contactPhone, String requestNote) {
		this(serviceCategories, scheduledAt, address, contactName, contactPhone, requestNote, null, null, null, null, null);
	}
}
