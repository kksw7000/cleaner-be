package com.cleaner.be.reservation.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.cleaner.be.reservation.ReservationStatus;
import com.cleaner.be.reservation.ServiceCategory;

/** 회원 예약 내역과 관리자 처리 화면이 공통으로 사용하는 복수 카테고리 예약 응답입니다. */
public record ReservationResponse(
	Long id,
	List<ServiceCategory> serviceCategories,
	LocalDateTime scheduledAt,
	String address,
	String zonecode,
	String roadAddress,
	String jibunAddress,
	String detailAddress,
	Boolean parkingAvailable,
	String contactName,
	String contactPhone,
	String requestNote,
	ReservationStatus status,
	Long memberId,
	String memberName,
	LocalDateTime createdAt,
	LocalDateTime updatedAt
) {
}
