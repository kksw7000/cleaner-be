package com.cleaner.be.reservation;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.auth.Role;
import com.cleaner.be.notification.NotificationService;
import com.cleaner.be.notification.NotificationType;
import com.cleaner.be.reservation.dto.ReservationResponse;

/** 예약 이벤트가 실제 상태 변경·삭제와 같은 트랜잭션 흐름에서 회원 알림을 만드는지 확인합니다. */
class ReservationServiceNotificationTest {

	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-27T03:00:00Z"), ZoneId.of("Asia/Seoul"));

	private ReservationRepository reservationRepository;
	private MemberRepository memberRepository;
	private NotificationService notificationService;
	private ReservationService reservationService;
	private ReservationSlotLockRepository slotLockRepository;
	private ReservationSlotGuardRepository guardRepository;
	private Member admin;
	private Member owner;
	private Reservation reservation;

	/** 관리자, 예약, 알림 저장 경계를 대역으로 준비해 이벤트 연결을 검증합니다. */
	@BeforeEach
	void setUp() {
		reservationRepository = mock(ReservationRepository.class);
		memberRepository = mock(MemberRepository.class);
		notificationService = mock(NotificationService.class);
		slotLockRepository = mock(ReservationSlotLockRepository.class);
		guardRepository = mock(ReservationSlotGuardRepository.class);
		reservationService = new ReservationService(reservationRepository, memberRepository, notificationService, FIXED_CLOCK,
			slotLockRepository, guardRepository);
		when(guardRepository.lockGuard(1L)).thenReturn(1L);
		when(slotLockRepository.existsByScheduledDateAndScheduledTime(any(), any())).thenReturn(false);
		when(reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusInAndIdNot(any(), any(), any(), any())).thenReturn(false);
		admin = mock(Member.class);
		owner = mock(Member.class);
		reservation = mock(Reservation.class);
		when(admin.getRole()).thenReturn(Role.ADMIN);
		when(memberRepository.findById(1L)).thenReturn(Optional.of(admin));
		when(reservationRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(reservation));
		when(reservationRepository.findById(2L)).thenReturn(Optional.of(reservation));
		when(reservationRepository.findByIdWithMember(2L)).thenReturn(Optional.of(reservation));
		when(reservation.getMember()).thenReturn(owner);
		when(reservation.getId()).thenReturn(2L);
		when(reservation.getStatus()).thenReturn(ReservationStatus.PENDING);
		when(owner.getId()).thenReturn(3L);
		when(owner.getName()).thenReturn("예약자");
	}

	/** 관리자는 예약 ID로 상세 응답을 조회하고, 예약자 정보도 응답에 포함합니다. */
	@Test
	void adminCanReadReservationDetails() {
		ReservationResponse response = reservationService.getReservationByAdmin(2L, 1L);

		assertEquals(2L, response.id());
		assertEquals(3L, response.memberId());
		assertEquals("예약자", response.memberName());
		verify(reservationRepository).findByIdWithMember(2L);
	}

	/** 예약을 승인하면 예약자에게 승인 알림을 만듭니다. */
	@Test
	void approvalCreatesNotificationForReservationOwner() {
		reservationService.updateStatusByAdmin(2L, 1L, ReservationStatus.APPROVED);
		verify(reservationRepository).findByIdForUpdate(2L);

		verify(notificationService).create(owner, reservation, NotificationType.RESERVATION_APPROVED, "예약이 완료되었습니다.");
	}

	/** 취소 상태의 구버전 값도 동일한 취소 알림으로 정규화합니다. */
	@Test
	void memberCancellationLoadsReservationWithWriteLock() {
		when(owner.getId()).thenReturn(2L);
		when(reservation.getStatus()).thenReturn(ReservationStatus.APPROVED);
		when(reservation.getScheduledAt()).thenReturn(LocalDateTime.of(2026, 10, 28, 10, 0));

		reservationService.cancelMyReservation(2L, 2L);

		verify(reservationRepository).findByIdForUpdate(2L);
	}

	/** 회원 예약 취소 시 예약자와 모든 관리자에게 취소 알림을 생성합니다. */
	@Test
	void memberCancellationNotifiesAdministrators() {
		Member secondAdmin = mock(Member.class);
		when(owner.getId()).thenReturn(2L);
		when(reservation.getStatus()).thenReturn(ReservationStatus.APPROVED);
		when(reservation.getScheduledAt()).thenReturn(LocalDateTime.of(2026, 10, 28, 10, 0));
		when(memberRepository.findAllByRole(Role.ADMIN)).thenReturn(List.of(admin, secondAdmin));

		reservationService.cancelMyReservation(2L, 2L);

		InOrder order = inOrder(notificationService);
		order.verify(notificationService).create(owner, reservation, NotificationType.RESERVATION_CANCELLED, "예약이 취소되었습니다.");
		order.verify(notificationService).create(admin, reservation, NotificationType.RESERVATION_CANCELLED, "예약자가 예약을 취소했습니다.");
		order.verify(notificationService).create(secondAdmin, reservation, NotificationType.RESERVATION_CANCELLED, "예약자가 예약을 취소했습니다.");
	}

	@Test
	void adminCannotCancelReservationThroughStatusUpdate() {
		assertThrows(ReservationCancellationNotAllowedException.class,
			() -> reservationService.updateStatusByAdmin(2L, 1L, ReservationStatus.CANCELED));
		verify(notificationService, never()).create(any(), any(), any(), any());
	}

	/** 실제 상태가 바뀌지 않은 요청은 같은 알림을 중복 생성하지 않습니다. */
	@Test
	void unchangedStatusDoesNotCreateDuplicateNotification() {
		reservationService.updateStatusByAdmin(2L, 1L, ReservationStatus.PENDING);

		verify(notificationService, never()).create(owner, reservation, NotificationType.RESERVATION_RECEIVED, "예약 요청이 접수되었습니다.");
	}

	/** 관리자 예약 삭제는 알림을 먼저 영속화한 다음 예약을 제거합니다. */
	@Test
	void deletionPersistsNotificationBeforeRemovingReservation() {
		reservationService.deleteReservationByAdmin(2L, 1L);

		InOrder order = inOrder(notificationService, reservationRepository);
		order.verify(notificationService).create(owner, null, NotificationType.RESERVATION_DELETED, "예약이 삭제되었습니다.");
		order.verify(reservationRepository).delete(reservation);
		order.verify(reservationRepository).flush();
	}
}
