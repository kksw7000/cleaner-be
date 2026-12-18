package com.cleaner.be.reservation;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.notification.NotificationService;
import com.cleaner.be.notification.NotificationType;
import com.cleaner.be.reservation.dto.ReservationCreateRequest;
import com.cleaner.be.reservation.dto.ReservationResponse;

/** 예약 날짜 정책이 한국 날짜와 활성 상태 조회를 기준으로 동작하는지 확인합니다. */
class ReservationDatePolicyTest {

	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-26T00:00:00Z"), ZoneId.of("Asia/Seoul"));

	private ReservationRepository reservationRepository;
	private MemberRepository memberRepository;
	private NotificationService notificationService;
	private ReservationService reservationService;
	private ReservationSlotLockRepository slotLockRepository;
	private ReservationSlotGuardRepository guardRepository;

	/** 예약 저장 경계와 회원 조회를 대역으로 만들어 날짜 규칙만 검증합니다. */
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
		when(reservationRepository.existsByScheduledDateAndScheduledTimeAndStatusIn(any(), any(), anyCollection())).thenReturn(false);
		when(reservationRepository.saveAndFlush(any(Reservation.class))).thenAnswer(invocation -> invocation.getArgument(0));
	}

	/** 한국 현재 시각보다 미래인 오늘의 허용 슬롯을 생성하며 자동 확정 알림을 보냅니다. */
	@Test
	void todayIsAllowed() {
		LocalDate today = LocalDate.now(FIXED_CLOCK);

		ReservationResponse response = reservationService.createReservation(1L, request(today.atTime(10, 0)));

		org.assertj.core.api.Assertions.assertThat(response.status()).isEqualTo(ReservationStatus.APPROVED);
		verify(notificationService).create(any(Member.class), any(Reservation.class), eq(NotificationType.RESERVATION_APPROVED),
			eq("예약이 완료되었습니다."));
	}

	/** 신규 주소 필드와 주차 여부가 예약 엔티티 및 생성 응답까지 유지되는지 확인합니다. */
	@Test
	void newAddressAndParkingFieldsArePersistedAndReturned() {
		LocalDate futureDate = LocalDate.now(FIXED_CLOCK).plusDays(1);
		ReservationCreateRequest request = new ReservationCreateRequest(
			java.util.List.of(ServiceCategory.MATTRESS), futureDate.atTime(10, 0),
			"서울시 중구 세종대로 110 101동 1001호", "예약자", "01012345678", "요청 사항",
			"04524", "서울시 중구 세종대로 110", "서울시 중구 태평로1가 31", "101동 1001호", false);

		ReservationResponse response = reservationService.createReservation(1L, request);

		org.assertj.core.api.Assertions.assertThat(response.address()).isEqualTo("서울시 중구 세종대로 110 101동 1001호");
		org.assertj.core.api.Assertions.assertThat(response.zonecode()).isEqualTo("04524");
		org.assertj.core.api.Assertions.assertThat(response.roadAddress()).isEqualTo("서울시 중구 세종대로 110");
		org.assertj.core.api.Assertions.assertThat(response.jibunAddress()).isEqualTo("서울시 중구 태평로1가 31");
		org.assertj.core.api.Assertions.assertThat(response.detailAddress()).isEqualTo("101동 1001호");
		org.assertj.core.api.Assertions.assertThat(response.parkingAvailable()).isFalse();
		org.assertj.core.api.Assertions.assertThat(response.requestNote()).isEqualTo("요청 사항");
	}

	/** 구형 요청은 단일 주소를 유지하고 추가 주소·주차 필드는 비워 예약을 생성합니다. */
	@Test
	void legacyRequestPreservesItsAddressWithoutStructuredFields() {
		LocalDate futureDate = LocalDate.now(FIXED_CLOCK).plusDays(1);
		ReservationCreateRequest request = new ReservationCreateRequest(
			java.util.List.of(ServiceCategory.MATTRESS), futureDate.atTime(10, 0),
			"  기존 주소  ", "예약자", "01012345678", null);

		ReservationResponse response = reservationService.createReservation(1L, request);

		org.assertj.core.api.Assertions.assertThat(response.address()).isEqualTo("기존 주소");
		org.assertj.core.api.Assertions.assertThat(response.zonecode()).isNull();
		org.assertj.core.api.Assertions.assertThat(response.roadAddress()).isNull();
		org.assertj.core.api.Assertions.assertThat(response.detailAddress()).isNull();
		org.assertj.core.api.Assertions.assertThat(response.parkingAvailable()).isNull();
	}

	/** 오늘 현재 시각과 같거나 지난 시간, 지원하지 않는 시간은 차단합니다. */
	@Test
	void todayCurrentOrPastTimeAndUnsupportedTimeAreRejected() {
		LocalDate today = LocalDate.now(FIXED_CLOCK);
		assertThatThrownBy(() -> reservationService.createReservation(1L, request(today.atTime(9, 0))))
			.isInstanceOf(ReservationPastDateException.class);
		assertThatThrownBy(() -> reservationService.createReservation(1L, request(today.atTime(8, 0))))
			.isInstanceOf(ReservationPastDateException.class);
		assertThatThrownBy(() -> reservationService.createReservation(1L, request(today.atTime(12, 0))))
			.isInstanceOf(InvalidReservationTimeException.class);
	}

	/** 대한민국 어제 날짜는 데이터베이스 조회나 저장 전에 예약 요청을 거부합니다. */
	@Test
	void pastDateIsRejected() {
		LocalDate yesterday = LocalDate.now(FIXED_CLOCK).minusDays(1);

		assertThatThrownBy(() -> reservationService.createReservation(1L, request(yesterday.atStartOfDay())))
			.isInstanceOf(ReservationPastDateException.class);
	}

	/** 회원 입력을 구성해 예약 서비스의 정책 경로를 직접 호출합니다. */
	private ReservationCreateRequest request(LocalDateTime scheduledAt) {
		return new ReservationCreateRequest(java.util.List.of(ServiceCategory.MATTRESS), scheduledAt, "주소", "예약자", "01012345678", null);
	}
}
