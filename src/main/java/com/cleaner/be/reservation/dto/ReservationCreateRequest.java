package com.cleaner.be.reservation.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.cleaner.be.reservation.ServiceCategory;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 회원 예약 요청을 전달하며 기존 단일 주소 요청과 구조화 주소 요청을 모두 지원합니다. */
public record ReservationCreateRequest(
	@NotEmpty List<@NotNull ServiceCategory> serviceCategories,
	@NotNull LocalDateTime scheduledAt,
	@NotBlank @Size(max = 511) String address,
	@NotBlank @Size(max = 30) String contactName,
	@NotBlank @Size(max = 20) String contactPhone,
	@Size(max = 2000) String requestNote,
	@Size(max = 10) String zonecode,
	@Size(max = 255) String roadAddress,
	@Size(max = 255) String jibunAddress,
	@Size(max = 255) String detailAddress,
	Boolean parkingAvailable
) {
	/** 구조화 필드를 일부라도 받으면 우편번호·도로명·상세 주소와 주차 선택을 모두 요구합니다. */
	@JsonIgnore
	@AssertTrue(message = "구조화 주소와 주차 가능 여부를 모두 입력해 주세요.")
	public boolean isStructuredAddressComplete() {
		boolean hasStructuredFields = zonecode != null || roadAddress != null || jibunAddress != null
			|| detailAddress != null || parkingAvailable != null;
		if (!hasStructuredFields) return true;
		return zonecode != null && !zonecode.isBlank()
			&& roadAddress != null && !roadAddress.isBlank()
			&& detailAddress != null && !detailAddress.isBlank()
			&& parkingAvailable != null;
	}

	/** 기존 서버 내부 호출의 컴파일 호환성을 유지하며 새 입력 필드는 미지정 상태로 둡니다. */
	public ReservationCreateRequest(List<ServiceCategory> serviceCategories, LocalDateTime scheduledAt, String address,
		String contactName, String contactPhone, String requestNote) {
		this(serviceCategories, scheduledAt, address, contactName, contactPhone, requestNote, null, null, null, null, null);
	}
}
