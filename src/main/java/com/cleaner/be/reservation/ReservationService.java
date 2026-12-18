package com.cleaner.be.reservation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.auth.Role;
import com.cleaner.be.notification.NotificationService;
import com.cleaner.be.notification.NotificationType;
import com.cleaner.be.reservation.dto.ReservationCreateRequest;
import com.cleaner.be.reservation.dto.ReservationAvailabilityResponse;
import com.cleaner.be.reservation.dto.ReservationPageResponse;
import com.cleaner.be.reservation.dto.ReservationResponse;

/** 예약 생성·조회·상태 변경 규칙을 처리해 Controller가 인증 정보와 DB 처리 세부 사항을 갖지 않게 합니다. */
@Service
public class ReservationService {

	private static final String SCHEDULED_SLOT_UNIQUE_CONSTRAINT = "uk_reservations_active_scheduled_slot";
	private static final List<ReservationStatus> ACTIVE_STATUSES = List.of(ReservationStatus.PENDING, ReservationStatus.APPROVED);
	public static final List<LocalTime> AVAILABLE_TIMES = List.of(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(10, 0),
		LocalTime.of(11, 0), LocalTime.of(13, 0), LocalTime.of(14, 0), LocalTime.of(15, 0), LocalTime.of(16, 0));

	private final ReservationRepository reservationRepository;
	private final MemberRepository memberRepository;
	private final NotificationService notificationService;
	private final Clock koreaClock;
	private final ReservationSlotLockRepository slotLockRepository;
	private final ReservationSlotGuardRepository guardRepository;

	public ReservationService(ReservationRepository reservationRepository, MemberRepository memberRepository,
		NotificationService notificationService, Clock koreaClock, ReservationSlotLockRepository slotLockRepository,
		ReservationSlotGuardRepository guardRepository) {
		this.reservationRepository = reservationRepository;
		this.memberRepository = memberRepository;
		this.notificationService = notificationService;
		this.koreaClock = koreaClock;
		this.slotLockRepository = slotLockRepository;
		this.guardRepository = guardRepository;
	}

	/** 로그인 회원을 예약자로 연결해 요청을 저장하고, 공백만 있는 문자열은 정리해 데이터 품질을 유지합니다. */
	@Transactional
	public ReservationResponse createReservation(Long memberId, ReservationCreateRequest request) {
		// 1. 회원·시간대 확인 → 2. DB guard lock 아래 예약·잠금 충돌 확인 → 3. 확정 예약과 알림 저장 순서로 처리합니다.
		Member member = findMember(memberId);
		if (member.getRole() != Role.USER) throw new ReservationAccessDeniedException();
		LocalDate scheduledDate = request.scheduledAt().toLocalDate();
		LocalTime scheduledTime = request.scheduledAt().toLocalTime();
		validateNotPastDateTime(scheduledDate, scheduledTime, LocalDateTime.now(koreaClock));
		validateAvailableTime(scheduledTime);
		lockSlotOperations();
		validateNotPastDateTime(scheduledDate, scheduledTime, LocalDateTime.now(koreaClock));
		if (slotLockRepository.existsByScheduledDateAndScheduledTime(scheduledDate, scheduledTime)
			|| reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusIn(scheduledDate, scheduledTime, ACTIVE_STATUSES)) {
			throw new ReservationDateUnavailableException();
		}
		try {
			String zonecode = normalizeNullableText(request.zonecode());
			String roadAddress = normalizeNullableText(request.roadAddress());
			String jibunAddress = normalizeNullableText(request.jibunAddress());
			String detailAddress = normalizeNullableText(request.detailAddress());
			// 새 주소 정보가 있으면 기존 address 컬럼에도 전체 주소를 남겨 구버전 조회 화면과 호환합니다.
			String address = roadAddress == null ? request.address().trim() : roadAddress + " " + detailAddress;
			Reservation reservation = reservationRepository.saveAndFlush(new Reservation(request.serviceCategories(), request.scheduledAt(),
				address, zonecode, roadAddress, jibunAddress, detailAddress,
				request.parkingAvailable(), request.contactName().trim(), request.contactPhone().trim(),
				normalizeNote(request.requestNote()), member));
			notificationService.create(member, reservation, NotificationType.RESERVATION_APPROVED, "예약이 완료되었습니다.");
			memberRepository.findAllByRole(Role.ADMIN).forEach(admin -> notificationService.create(admin, reservation,
				NotificationType.RESERVATION_RECEIVED, "새 예약이 등록되었습니다."));
			return toResponse(reservation);
		} catch (DataIntegrityViolationException exception) {
			// 날짜 고유 제약 위반만 예약 충돌로 바꾸고, 회원 FK 등 다른 데이터 오류는 원래 원인을 유지합니다.
			if (isScheduledSlotUniqueConstraintViolation(exception)) {
				throw new ReservationDateUnavailableException();
			}
			throw exception;
		}
	}

	/** 관리자가 예약과 겹치지 않는 시간대를 데이터베이스에 잠급니다. */
	@Transactional
	public void lockSlot(Long adminId, LocalDate date, LocalTime time) {
		validateAdmin(findMember(adminId));
		validateAvailableTime(time);
		validateNotPastDateTime(date, time, LocalDateTime.now(koreaClock));
		lockSlotOperations();
		validateNotPastDateTime(date, time, LocalDateTime.now(koreaClock));
		if (reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusIn(date, time, ACTIVE_STATUSES)) {
			throw new ReservationSlotConflictException();
		}
		if (!slotLockRepository.existsByScheduledDateAndScheduledTime(date, time)) slotLockRepository.saveAndFlush(new ReservationSlotLock(date, time));
	}

	/** 관리자가 잠근 시간대를 데이터베이스에서 해제합니다. */
	@Transactional
	public void unlockSlot(Long adminId, LocalDate date, LocalTime time) {
		validateAdmin(findMember(adminId));
		validateAvailableTime(time);
		lockSlotOperations();
		slotLockRepository.deleteByScheduledDateAndScheduledTime(date, time);
	}

	/** 관리자에게 선택한 날짜의 모든 예약 가능 시간 잠금을 한 번에 적용합니다. */
	@Transactional
	public void lockDay(Long adminId, LocalDate date) {
		validateAdmin(findMember(adminId));
		validateNotPastDate(date);
		lockSlotOperations();
		validateNotPastDate(date);
		if (reservationRepository.existsByScheduledDateAndStatusIn(date, ACTIVE_STATUSES)) {
			throw new ReservationSlotConflictException();
		}
		for (LocalTime time : AVAILABLE_TIMES) {
			if (!slotLockRepository.existsByScheduledDateAndScheduledTime(date, time)) {
				slotLockRepository.save(new ReservationSlotLock(date, time));
			}
		}
	}

	/** 관리자가 선택한 날짜에 적용한 전체 시간 잠금을 해제합니다. */
	@Transactional
	public void unlockDay(Long adminId, LocalDate date) {
		validateAdmin(findMember(adminId));
		lockSlotOperations();
		for (LocalTime time : AVAILABLE_TIMES) slotLockRepository.deleteByScheduledDateAndScheduledTime(date, time);
	}

	/** 관리자 달력에 예약과 잠금 상태를 표시하기 위해 월별 가용성을 반환합니다. */
	@Transactional(readOnly = true)
	public List<ReservationAvailabilityResponse> getAdminSlotLocks(Long adminId, int year, int month) {
		validateAdmin(findMember(adminId));
		return getMonthlyAvailability(year, month);
	}

	/** 대한민국 날짜를 기준으로 오늘은 허용하고 과거 날짜만 거부합니다. */
	private void validateNotPastDate(LocalDate scheduledDate) {
		if (scheduledDate.isBefore(LocalDate.now(koreaClock))) {
			throw new ReservationPastDateException();
		}
	}

	/** 하나의 기준 시각으로 예약 날짜와 시간이 과거인지 함께 확인합니다. */
	private void validateNotPastDateTime(LocalDate scheduledDate, LocalTime scheduledTime, LocalDateTime now) {
		if (scheduledDate.isBefore(now.toLocalDate())
			|| (scheduledDate.equals(now.toLocalDate()) && !scheduledTime.isAfter(now.toLocalTime()))) {
			throw new ReservationPastDateException();
		}
	}

	/** 예외 원인 체인에서 날짜 고유 제약 위반만 찾아 동시 예약 충돌인지 구분합니다. */
	private boolean isScheduledSlotUniqueConstraintViolation(DataIntegrityViolationException exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof ConstraintViolationException constraintViolation
				&& SCHEDULED_SLOT_UNIQUE_CONSTRAINT.equals(constraintViolation.getConstraintName())) {
				return true;
			}
			cause = cause.getCause();
		}
		return false;
	}

	/** 날짜와 시간을 모두 검증해 허용된 정시 예약만 생성·잠금하게 합니다. */
	private void validateAvailableTime(LocalTime time) {
		if (!AVAILABLE_TIMES.contains(time)) throw new InvalidReservationTimeException();
	}

	/** 단일 DB guard row를 잠가 예약 생성과 관리자 잠금의 검사·저장을 원자 구간으로 묶습니다. */
	private void lockSlotOperations() {
		if (guardRepository.lockGuard(1L) == null) throw new IllegalStateException("예약 슬롯 guard가 초기화되지 않았습니다.");
	}

	/** 선택 가능한 날짜를 달력에 표시하도록 대한민국 기준 해당 월의 날짜와 활성 예약 여부를 반환합니다. */
	@Transactional(readOnly = true)
	public List<ReservationAvailabilityResponse> getMonthlyAvailability(int year, int month) {
		LocalDate firstDate = LocalDate.of(year, month, 1);
		LocalDate lastDate = firstDate.withDayOfMonth(firstDate.lengthOfMonth());
		Set<String> occupiedSlots = reservationRepository.findOccupiedSlotsBetween(firstDate, lastDate, ACTIVE_STATUSES).stream()
			.map(row -> row[0] + "T" + row[1]).collect(java.util.stream.Collectors.toSet());
		Set<String> lockedSlots = slotLockRepository.findByScheduledDateBetween(firstDate, lastDate).stream()
			.map(slot -> slot.getScheduledDate() + "T" + slot.getScheduledTime()).collect(java.util.stream.Collectors.toSet());
		LocalDateTime now = LocalDateTime.now(koreaClock);
		return firstDate.datesUntil(lastDate.plusDays(1))
			.map(date -> {
				List<ReservationTimeSlotResponse> slots = AVAILABLE_TIMES.stream().map(time -> {
					String key = date + "T" + time;
					boolean reserved = occupiedSlots.contains(key);
					boolean locked = lockedSlots.contains(key);
					boolean future = date.atTime(time).isAfter(now);
					return new ReservationTimeSlotResponse(time, !reserved && !locked && future, locked, reserved);
				}).toList();
				return new ReservationAvailabilityResponse(date, slots.stream().anyMatch(ReservationTimeSlotResponse::available), slots);
			})
			.toList();
	}

	/** 로그인 회원의 예약만 반환해 회원 간 연락처와 주소가 노출되지 않도록 합니다. */
	@Transactional(readOnly = true)
	public List<ReservationResponse> getMyReservations(Long memberId) {
		return reservationRepository.findByMemberIdOrderByCreatedAtDesc(memberId).stream().map(this::toResponse).toList();
	}

	/** 회원은 본인 예약 중 진행 전인 예약만 취소할 수 있습니다. */
	@Transactional
	public ReservationResponse cancelMyReservation(Long reservationId, Long memberId) {
		Reservation reservation = findReservationForUpdate(reservationId);
		if (!reservation.getMember().getId().equals(memberId)) throw new ReservationAccessDeniedException();
		if (!ACTIVE_STATUSES.contains(reservation.getStatus())
			|| !reservation.getScheduledAt().isAfter(java.time.LocalDateTime.now(koreaClock))) {
			throw new ReservationCancellationNotAllowedException();
		}
		reservation.updateStatus(ReservationStatus.CANCELLED);
		notificationService.create(reservation.getMember(), reservation, NotificationType.RESERVATION_CANCELLED, "예약이 취소되었습니다.");
		// 취소 사실을 관리자도 바로 확인하도록 예약 상태와 같은 트랜잭션에서 전체 관리자에게 알립니다.
		memberRepository.findAllByRole(Role.ADMIN).forEach(admin -> notificationService.create(admin, reservation,
			NotificationType.RESERVATION_CANCELLED, "예약자가 예약을 취소했습니다."));
		return toResponse(reservation);
	}

	/** 관리자만 예약을 페이지 단위로 조회할 수 있게 역할을 다시 검증해 대량 예약을 한 번에 읽지 않도록 합니다. */
	@Transactional(readOnly = true)
	public ReservationPageResponse getReservationsByAdmin(Long adminId, int page, int size) {
		return getReservationsByAdmin(adminId, page, size, null);
	}

	/** 관리자 상태 필터가 있으면 해당 상태만 조회하고, 없으면 전체 예약을 최신순 페이지로 반환합니다. */
	@Transactional(readOnly = true)
	public ReservationPageResponse getReservationsByAdmin(Long adminId, int page, int size, ReservationStatus status) {
		// 관리자 확인 → 최신순 페이지 조회 → API 페이지 응답 변환 순서로 처리합니다.
		validateAdmin(findMember(adminId));
		PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt")));
		Page<Reservation> reservations = status == null ? reservationRepository.findAllByOrderByCreatedAtDesc(pageRequest)
			: status == ReservationStatus.CANCELLED || status == ReservationStatus.CANCELED
				? reservationRepository.findByStatusInOrderByCreatedAtDesc(List.of(ReservationStatus.CANCELLED, ReservationStatus.CANCELED), pageRequest)
				: reservationRepository.findByStatusOrderByCreatedAtDesc(status, pageRequest);
		return new ReservationPageResponse(reservations.map(this::toResponse).getContent(), reservations.getNumber(),
			reservations.getSize(), reservations.getTotalElements(), reservations.getTotalPages(), reservations.isFirst(), reservations.isLast());
	}

	/** 관리자가 예약 단건을 조회하도록 권한과 존재 여부를 확인한 뒤 상세 DTO로 변환합니다. */
	@Transactional(readOnly = true)
	public ReservationResponse getReservationByAdmin(Long reservationId, Long adminId) {
		validateAdmin(findMember(adminId));
		Reservation reservation = reservationRepository.findByIdWithMember(reservationId)
			.orElseThrow(ReservationNotFoundException::new);
		return toResponse(reservation);
	}

	/** 관리자 권한을 확인한 뒤 예약 상태만 변경해 회원이 승인·완료 처리를 임의로 수행하지 못하게 합니다. */
	@Transactional
	public ReservationResponse updateStatusByAdmin(Long reservationId, Long adminId, ReservationStatus status) {
		// 관리자 확인 → 예약 조회 → 상태 변경 및 감사 시각 반영 → 알림 저장 → 응답 변환 순서로 처리합니다.
		validateAdmin(findMember(adminId));
		if (status == ReservationStatus.CANCELLED || status == ReservationStatus.CANCELED) {
			throw new ReservationCancellationNotAllowedException("예약 취소는 일반 회원이 본인 예약에서 진행해야 합니다.");
		}
		Reservation reservation = findReservationForUpdate(reservationId);
		ReservationStatus previousStatus = reservation.getStatus();
		if (previousStatus == ReservationStatus.COMPLETED && status != ReservationStatus.COMPLETED) {
			throw new ReservationStatusChangeNotAllowedException();
		}
		// 비활성 예약을 다시 활성화할 때 기존 활성 예약과 날짜가 겹치는지 먼저 검사합니다.
		if (ACTIVE_STATUSES.contains(status) && !ACTIVE_STATUSES.contains(reservation.getStatus())) {
			lockSlotOperations();
			if (slotLockRepository.existsByScheduledDateAndScheduledTime(reservation.getScheduledDate(), reservation.getScheduledTime())
				|| reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusInAndIdNot(reservation.getScheduledDate(),
					reservation.getScheduledTime(), ACTIVE_STATUSES, reservationId)) throw new ReservationDateUnavailableException();
		}
		reservation.updateStatus(status);
		// 응답 전에 변경 감지를 실행해 AuditingEntityListener가 기록한 수정 시각을 포함합니다.
		try {
			reservationRepository.flush();
		} catch (DataIntegrityViolationException exception) {
			if (isScheduledSlotUniqueConstraintViolation(exception)) {
				throw new ReservationDateUnavailableException();
			}
			throw exception;
		}
		if (previousStatus != status) {
			NotificationType notificationType = notificationTypeFor(status);
			notificationService.create(reservation.getMember(), reservation, notificationType, messageFor(status));
		}
		return toResponse(reservation);
	}

	/** 관리자 예약 삭제 시 먼저 알림을 영속화하고 예약 FK는 마이그레이션의 SET NULL로 보존합니다. */
	@Transactional
	public void deleteReservationByAdmin(Long reservationId, Long adminId) {
		validateAdmin(findMember(adminId));
		Reservation reservation = findReservation(reservationId);
		notificationService.create(reservation.getMember(), null, NotificationType.RESERVATION_DELETED, "예약이 삭제되었습니다.");
		reservationRepository.delete(reservation);
		reservationRepository.flush();
	}

	/** 예약 상태를 회원 알림 유형으로 변환해 상태가 바뀔 때마다 알맞은 메시지를 선택합니다. */
	private NotificationType notificationTypeFor(ReservationStatus status) {
		return switch (status) {
			case PENDING -> NotificationType.RESERVATION_RECEIVED;
			case APPROVED -> NotificationType.RESERVATION_APPROVED;
			case REJECTED -> NotificationType.RESERVATION_REJECTED;
			case CANCELLED, CANCELED -> NotificationType.RESERVATION_CANCELLED;
			case COMPLETED -> NotificationType.RESERVATION_COMPLETED;
		};
	}

	/** 현재 상태의 의미를 짧은 웹 알림 문구로 변환해 프론트엔드가 바로 표시하게 합니다. */
	private String messageFor(ReservationStatus status) {
		return switch (status) {
			case PENDING -> "예약 요청이 접수되었습니다.";
			case APPROVED -> "예약이 완료되었습니다.";
			case REJECTED -> "예약이 거절되었습니다.";
			case CANCELLED, CANCELED -> "예약이 취소되었습니다.";
			case COMPLETED -> "예약이 완료되었습니다.";
		};
	}

	/** 잘못된 인증 ID는 예약 작업에 사용할 수 없으므로 권한 예외로 변환합니다. */
	private Member findMember(Long memberId) {
		return memberRepository.findById(memberId).orElseThrow(ReservationAccessDeniedException::new);
	}

	/** 존재하지 않는 예약 ID를 예약 전용 예외로 변환해 호출자가 원인을 구분하게 합니다. */
	private Reservation findReservation(Long reservationId) {
		return reservationRepository.findById(reservationId).orElseThrow(ReservationNotFoundException::new);
	}

	/** 상태를 확인한 뒤 변경하는 동안 예약 행이 다른 요청에 의해 변경되지 않도록 잠급니다. */
	private Reservation findReservationForUpdate(Long reservationId) {
		return reservationRepository.findByIdForUpdate(reservationId).orElseThrow(ReservationNotFoundException::new);
	}

	/** ADMIN 역할이 아닌 회원의 처리 요청을 거부해 URL 보안 설정 외에도 도메인 규칙을 유지합니다. */
	private void validateAdmin(Member member) {
		if (member.getRole() != Role.ADMIN) {
			throw new ReservationAccessDeniedException();
		}
	}

	/** 선택 입력인 요청 사항은 빈 문자열 대신 null로 정규화해 저장 의미를 일관되게 만듭니다. */
	private String normalizeNote(String requestNote) {
		if (requestNote == null || requestNote.isBlank()) {
			return null;
		}
		return requestNote.trim();
	}

	/** 주소의 선택 필드는 앞뒤 공백을 제거하고 빈 문자열 대신 null로 저장합니다. */
	private String normalizeNullableText(String value) {
		if (value == null || value.isBlank()) return null;
		return value.trim();
	}

	/** 엔티티와 회원 정보를 API 응답으로 옮겨 JPA 프록시와 내부 구조가 외부에 노출되지 않게 합니다. */
	private ReservationResponse toResponse(Reservation reservation) {
		return new ReservationResponse(reservation.getId(), List.copyOf(reservation.getServiceCategories()), reservation.getScheduledAt(),
			reservation.getAddress(), reservation.getZonecode(), reservation.getRoadAddress(), reservation.getJibunAddress(),
			reservation.getDetailAddress(), reservation.getParkingAvailable(), reservation.getContactName(),
			reservation.getContactPhone(), reservation.getRequestNote(),
			reservation.getStatus(), reservation.getMember().getId(), reservation.getMember().getName(), reservation.getCreatedAt(),
			reservation.getUpdatedAt());
	}
}
