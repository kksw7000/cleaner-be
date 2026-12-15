package com.cleaner.be.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.notification.NotificationService;
import com.cleaner.be.reservation.dto.ReservationCreateRequest;

/** 예약 생성은 날짜 고유 제약만 도메인 충돌로 변환하고 다른 DB 오류는 보존하는지 확인합니다. */
class ReservationServiceConstraintTest {

	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneId.of("Asia/Seoul"));

	private ReservationRepository reservationRepository;
	private MemberRepository memberRepository;
	private NotificationService notificationService;
	private ReservationService reservationService;
	private ReservationSlotLockRepository slotLockRepository;
	private ReservationSlotGuardRepository guardRepository;

	/** 저장 경계의 예외 처리만 독립적으로 검증하도록 repository 의존성을 대역으로 준비합니다. */
	@BeforeEach
	void setUp() {
		reservationRepository = mock(ReservationRepository.class);
		memberRepository = mock(MemberRepository.class);
		notificationService = mock(NotificationService.class);
		slotLockRepository = mock(ReservationSlotLockRepository.class);
		guardRepository = mock(ReservationSlotGuardRepository.class);
		reservationService = new ReservationService(reservationRepository, memberRepository, notificationService, FIXED_CLOCK,
			slotLockRepository, guardRepository);
		Member member = mock(Member.class);
		when(member.getRole()).thenReturn(com.cleaner.be.auth.Role.USER);
		when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
		when(guardRepository.lockGuard(1L)).thenReturn(1L);
		when(slotLockRepository.existsByScheduledDateAndScheduledTime(any(), any())).thenReturn(false);
		when(reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusIn(any(), any(), any())).thenReturn(false);
	}

	/** 동시 예약으로 같은 시간 슬롯 unique constraint가 위반되면 예약 불가 도메인 예외로 바꿉니다. */
	@Test
	void scheduledDateUniqueConstraintBecomesReservationUnavailable() {
		DataIntegrityViolationException databaseException = integrityViolation("uk_reservations_active_scheduled_slot");
		when(reservationRepository.saveAndFlush(any(Reservation.class))).thenThrow(databaseException);

		assertThatThrownBy(this::createReservation)
			.isInstanceOf(ReservationDateUnavailableException.class);
	}

	/** 회원 외래 키 등 날짜 외 제약 위반은 변환하지 않고 원래 데이터 접근 예외를 유지합니다. */
	@Test
	void unrelatedConstraintViolationIsRethrownUnchanged() {
		DataIntegrityViolationException databaseException = integrityViolation("fk_reservations_member_id");
		when(reservationRepository.saveAndFlush(any(Reservation.class))).thenThrow(databaseException);

		assertThatThrownBy(this::createReservation)
			.isSameAs(databaseException);
	}

	@Test
	void reservationIsRevalidatedAfterWaitingForGuard() {
		Clock advancingClock = mock(Clock.class);
		when(advancingClock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
		when(advancingClock.instant()).thenReturn(
			Instant.parse("2026-10-26T00:00:00Z"), Instant.parse("2026-10-27T00:00:00Z"));
		reservationService = new ReservationService(reservationRepository, memberRepository, notificationService,
			advancingClock, slotLockRepository, guardRepository);

		assertThatThrownBy(() -> reservationService.createReservation(1L, new ReservationCreateRequest(
			java.util.List.of(ServiceCategory.MATTRESS), LocalDate.of(2026, 10, 26).atTime(LocalTime.of(10, 0)),
			"주소", "예약자", "01012345678", null)))
			.isInstanceOf(ReservationPastDateException.class);

		verify(reservationRepository, never()).saveAndFlush(any(Reservation.class));
	}

	@Test
	void monthlyAvailabilityComparesEachSlotAgainstOneFullCurrentDateTime() {
		when(reservationRepository.findOccupiedSlotsBetween(any(), any(), any())).thenReturn(java.util.List.of());
		when(slotLockRepository.findByScheduledDateBetween(any(), any())).thenReturn(java.util.List.of());

		var availability = reservationService.getMonthlyAvailability(2026, 10);
		var yesterdayMorning = availability.stream().filter(day -> day.date().equals(LocalDate.of(2026, 10, 25)))
			.flatMap(day -> day.slots().stream()).filter(slot -> slot.time().equals(LocalTime.of(16, 0))).findFirst().orElseThrow();
		var todayFuture = availability.stream().filter(day -> day.date().equals(LocalDate.of(2026, 10, 26)))
			.flatMap(day -> day.slots().stream()).filter(slot -> slot.time().equals(LocalTime.of(10, 0))).findFirst().orElseThrow();
		var tomorrowMorning = availability.stream().filter(day -> day.date().equals(LocalDate.of(2026, 10, 27)))
			.flatMap(day -> day.slots().stream()).filter(slot -> slot.time().equals(LocalTime.of(8, 0))).findFirst().orElseThrow();

		assertThat(yesterdayMorning.available()).isFalse();
		assertThat(todayFuture.available()).isTrue();
		assertThat(tomorrowMorning.available()).isTrue();
	}

	/** 유효한 요청으로 실제 예약 생성 경로의 저장 예외 변환을 실행합니다. */
	private void createReservation() {
		reservationService.createReservation(1L, new ReservationCreateRequest(
			java.util.List.of(ServiceCategory.MATTRESS),
			LocalDateTime.now(FIXED_CLOCK).plusDays(1).withHour(10),
			"주소",
			"예약자",
			"01012345678",
			null));
	}

	/** Hibernate 제약 위반 원인을 Spring 데이터 예외 아래에 감싸 테스트합니다. */
	private DataIntegrityViolationException integrityViolation(String constraintName) {
		ConstraintViolationException cause = new ConstraintViolationException(
			"constraint violation", new SQLException("constraint violation"), constraintName);
		return new DataIntegrityViolationException("could not execute statement", cause);
	}
}
