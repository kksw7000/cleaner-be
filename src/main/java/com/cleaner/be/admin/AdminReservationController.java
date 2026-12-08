package com.cleaner.be.admin;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.cleaner.be.auth.InvalidCredentialsException;
import com.cleaner.be.reservation.ReservationService;
import com.cleaner.be.reservation.dto.ReservationPageResponse;
import com.cleaner.be.reservation.dto.ReservationResponse;
import com.cleaner.be.reservation.dto.ReservationStatusUpdateRequest;
import com.cleaner.be.reservation.ReservationStatus;
import com.cleaner.be.reservation.ReservationSlotLockRequest;
import com.cleaner.be.reservation.dto.ReservationAvailabilityResponse;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Year;
import java.time.Clock;
import java.time.ZoneId;
import jakarta.validation.constraints.NotNull;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** 관리자 예약 HTTP 진입점으로, SecurityConfig의 ADMIN 인가 후 예약 서비스에 처리 요청을 전달합니다. */
@RestController
@Validated
@RequestMapping("/admin/reservations")
public class AdminReservationController {
	private static final Clock KOREA_CLOCK = Clock.system(ZoneId.of("Asia/Seoul"));

	private final ReservationService reservationService;

	public AdminReservationController(ReservationService reservationService) {
		this.reservationService = reservationService;
	}

	/** 관리자에게 최신 요청순 예약을 페이지 단위로 제공해 예약이 많아도 응답 크기를 제한합니다. */
	@GetMapping
	public ReservationPageResponse getReservations(@RequestParam(defaultValue = "0") @Min(0) int page,
		@RequestParam(defaultValue = "10") @Min(1) @Max(100) int size,
		@RequestParam(required = false) ReservationStatus status) {
		return reservationService.getReservationsByAdmin(currentMemberId(), page, size, status);
	}

	/** 관리자 상세 페이지에 예약 단건 정보를 제공하고, 권한 검증은 예약 서비스에 위임합니다. */
	@GetMapping("/{id}")
	public ReservationResponse getReservation(@PathVariable Long id) {
		return reservationService.getReservationByAdmin(id, currentMemberId());
	}

	/** 관리자 요청의 상태 값을 특정 예약에 반영하고, 변경 후 예약 정보를 반환합니다. */
	@PatchMapping("/{id}/status")
	public ReservationResponse updateStatus(@PathVariable Long id,
		@Valid @RequestBody ReservationStatusUpdateRequest request) {
		return reservationService.updateStatusByAdmin(id, currentMemberId(), request.status());
	}

	/** 관리자가 예약을 삭제하면 알림을 남겨 예약자의 다음 페이지 방문 때 삭제 사실을 표시합니다. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteReservation(@PathVariable Long id) {
		reservationService.deleteReservationByAdmin(id, currentMemberId());
	}

	/** 관리자 달력에 월별 예약 현황과 잠금 상태를 제공하며 ADMIN 역할을 서비스에서도 재검증합니다. */
	@GetMapping("/slots")
	public java.util.List<ReservationAvailabilityResponse> getSlots(@RequestParam int year,
		@RequestParam @Min(1) @Max(12) int month) {
		int currentYear = Year.now(KOREA_CLOCK).getValue();
		if (year < currentYear - 3 || year > currentYear + 3) throw new com.cleaner.be.reservation.ReservationYearOutOfRangeException(currentYear - 3, currentYear + 3);
		return reservationService.getAdminSlotLocks(currentMemberId(), year, month);
	}

	/** 관리자가 특정 날짜와 허용 시간대의 신규 예약을 잠급니다. */
	@PostMapping("/slots")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void lockSlot(@Valid @RequestBody ReservationSlotLockRequest request) {
		reservationService.lockSlot(currentMemberId(), request.date(), request.time());
	}

	/** 관리자가 특정 슬롯의 예약 잠금을 해제합니다. */
	@DeleteMapping("/slots")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unlockSlot(@RequestParam @NotNull LocalDate date, @RequestParam @NotNull LocalTime time) {
		reservationService.unlockSlot(currentMemberId(), date, time);
	}

	/** 선택한 날짜의 모든 예약 가능 시간대를 한 번에 잠급니다. */
	@PostMapping("/slots/day")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void lockDay(@RequestParam @NotNull LocalDate date) {
		reservationService.lockDay(currentMemberId(), date);
	}

	/** 선택한 날짜의 모든 관리자 시간 잠금을 해제합니다. */
	@DeleteMapping("/slots/day")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unlockDay(@RequestParam @NotNull LocalDate date) {
		reservationService.unlockDay(currentMemberId(), date);
	}

	/** 인증 필터가 저장한 관리자 ID를 읽고, 유효한 숫자 ID가 없으면 인증 오류로 처리합니다. */
	private Long currentMemberId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof Number memberId)) {
			throw new InvalidCredentialsException();
		}
		return memberId.longValue();
	}
}
