package com.cleaner.be.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.auth.Role;
import com.cleaner.be.notification.NotificationRepository;
import com.cleaner.be.notification.NotificationService;
import com.cleaner.be.notification.NotificationType;
import com.cleaner.be.reservation.dto.ReservationCreateRequest;

/** 실제 H2 DB에서 예약·잠금 충돌과 동시 요청 직렬화를 검증합니다. */
@SpringBootTest
class ReservationSlotConcurrencyTest {
	@Autowired private ReservationService service;
	@Autowired private ReservationRepository reservations;
	@Autowired private ReservationSlotLockRepository locks;
	@Autowired private MemberRepository members;
	@Autowired private NotificationRepository notifications;
	@Autowired private NotificationService notificationService;
	private Member user;
	private Member admin;
	private Member secondAdmin;
	private final LocalDate date = LocalDate.now().plusDays(4);

	@BeforeEach
	void setUp() throws Exception {
		notifications.deleteAll();
		reservations.deleteAll();
		locks.deleteAll();
		members.deleteAll();
		user = members.save(new Member("slot-user@example.com", "hash", "회원", "01011112222"));
		admin = new Member("slot-admin@example.com", "hash", "관리자", "01033334444");
		setRole(admin, Role.ADMIN);
		admin = members.save(admin);
		secondAdmin = new Member("slot-admin-two@example.com", "hash", "관리자2", "01044445555");
		setRole(secondAdmin, Role.ADMIN);
		secondAdmin = members.save(secondAdmin);
	}

	@AfterEach
	void cleanUp() {
		notifications.deleteAll();
		reservations.deleteAll();
		locks.deleteAll();
		members.deleteAll();
	}

	@Test
	void sameDateAndTimeConflictsButDifferentTimeIsAcceptedAndCancelReleasesSlot() {
		var first = service.createReservation(user.getId(), request(date, LocalTime.of(10, 0)));
		assertThat(first.status()).isEqualTo(ReservationStatus.APPROVED);
		assertThatThrownBy(() -> service.createReservation(user.getId(), request(date, LocalTime.of(10, 0))))
			.isInstanceOf(ReservationDateUnavailableException.class);
		assertThat(service.createReservation(user.getId(), request(date, LocalTime.of(11, 0))).status())
			.isEqualTo(ReservationStatus.APPROVED);
		Reservation reservation = reservations.findById(first.id()).orElseThrow();
		reservation.updateStatus(ReservationStatus.CANCELED);
		reservations.saveAndFlush(reservation);
		assertThat(service.createReservation(user.getId(), request(date, LocalTime.of(10, 0))).status())
			.isEqualTo(ReservationStatus.APPROVED);
	}

	@Test
	@Transactional
	void reservationAddressAndParkingFieldsAreSavedAlongsideMultipleCategories() {
		var response = service.createReservation(user.getId(), new ReservationCreateRequest(
			java.util.List.of(ServiceCategory.MATTRESS, ServiceCategory.FABRIC),
			date.atTime(LocalTime.of(10, 0)), "서울시 중구 세종대로 110 101동 1001호", "예약자", "01011112222", "요청 사항",
			"04524", "서울시 중구 세종대로 110", "서울시 중구 태평로1가 31", "101동 1001호", false));

		assertThat(response.serviceCategories()).containsExactly(ServiceCategory.MATTRESS, ServiceCategory.FABRIC);
		Reservation saved = reservations.findById(response.id()).orElseThrow();
		assertThat(saved.getServiceCategories())
			.containsExactly(ServiceCategory.MATTRESS, ServiceCategory.FABRIC);
		assertThat(saved.getAddress()).isEqualTo("서울시 중구 세종대로 110 101동 1001호");
		assertThat(saved.getZonecode()).isEqualTo("04524");
		assertThat(saved.getRoadAddress()).isEqualTo("서울시 중구 세종대로 110");
		assertThat(saved.getJibunAddress()).isEqualTo("서울시 중구 태평로1가 31");
		assertThat(saved.getDetailAddress()).isEqualTo("101동 1001호");
		assertThat(saved.getParkingAvailable()).isFalse();
		assertThat(reservations.count()).isEqualTo(1);
	}

	@Test
	void lockAppearsInAvailabilityConflictsWithBookingAndUnlockReopensSlot() {
		service.lockSlot(admin.getId(), date, LocalTime.of(13, 0));
		var day = service.getMonthlyAvailability(date.getYear(), date.getMonthValue()).stream()
			.filter(item -> item.date().equals(date)).findFirst().orElseThrow();
		var slot = day.slots().stream().filter(item -> item.time().equals(LocalTime.of(13, 0))).findFirst().orElseThrow();
		assertThat(slot).satisfies(value -> { assertThat(value.locked()).isTrue(); assertThat(value.available()).isFalse(); });
		assertThatThrownBy(() -> service.createReservation(user.getId(), request(date, LocalTime.of(13, 0))))
			.isInstanceOf(ReservationDateUnavailableException.class);
		service.unlockSlot(admin.getId(), date, LocalTime.of(13, 0));
		assertThat(service.createReservation(user.getId(), request(date, LocalTime.of(13, 0))).status())
			.isEqualTo(ReservationStatus.APPROVED);
	}

	@Test
	void concurrentBookingRequestsCreateOnlyOneReservationAndAdminsReceiveNotification() throws Exception {
		var pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Boolean> request = () -> {
				try { service.createReservation(user.getId(), request(date, LocalTime.of(14, 0))); return true; }
				catch (ReservationDateUnavailableException exception) { return false; }
			};
		var results = pool.invokeAll(java.util.List.of(request, request));
		assertThat(results.stream().filter(future -> {
			try { return future.get(); } catch (Exception exception) { throw new RuntimeException(exception); }
		})).hasSize(1);
		assertThat(reservations.count()).isEqualTo(1);
		var createdNotifications = notifications.findAll();
		assertThat(createdNotifications).hasSize(3);
		assertThat(createdNotifications.stream().filter(notification -> notification.getMember().getId().equals(user.getId())))
			.hasSize(1);
		var adminNotifications = createdNotifications.stream()
			.filter(notification -> notification.getMember().getId().equals(admin.getId())
				|| notification.getMember().getId().equals(secondAdmin.getId())).toList();
		assertThat(adminNotifications).hasSize(2);
		assertThat(adminNotifications).allSatisfy(notification ->
			assertThat(notification.getMessage()).isEqualTo("새 예약이 등록되었습니다."));
		} finally { pool.shutdownNow(); }
	}

	/** 회원 취소 뒤 실제 DB의 관리자 알림 목록과 미읽음 개수가 모두 갱신되는지 확인합니다. */
	@Test
	void memberCancellationPersistsUnreadNotificationsForAllAdmins() {
		var reservation = service.createReservation(user.getId(), request(date, LocalTime.of(8, 0)));
		notifications.deleteAll();

		service.cancelMyReservation(reservation.id(), user.getId());

		for (Member recipient : java.util.List.of(admin, secondAdmin)) {
			var home = notificationService.getHomeNotifications(recipient.getId());
			assertThat(home.unreadCount()).isEqualTo(1);
			assertThat(home.notifications()).singleElement().satisfies(notification -> {
				assertThat(notification.type()).isEqualTo(NotificationType.RESERVATION_CANCELLED);
				assertThat(notification.message()).isEqualTo("예약자가 예약을 취소했습니다.");
				assertThat(notification.reservationId()).isEqualTo(reservation.id());
				assertThat(notification.readAt()).isNull();
			});
		}
	}

	@Test
	void concurrentBookingAndLockCannotOccupyTheSameSlot() throws Exception {
		var pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Boolean> booking = () -> {
				try { service.createReservation(user.getId(), request(date, LocalTime.of(16, 0))); return true; }
				catch (ReservationDateUnavailableException exception) { return false; }
			};
			Callable<Boolean> locking = () -> {
				try { service.lockSlot(admin.getId(), date, LocalTime.of(16, 0)); return true; }
				catch (ReservationSlotConflictException exception) { return false; }
			};
			var results = pool.invokeAll(java.util.List.of(booking, locking));
			assertThat(results.get(0).get() ^ results.get(1).get()).isTrue();
			assertThat(reservations.existsByScheduledDateAndScheduledTimeAndStatusIn(date, LocalTime.of(16, 0),
				java.util.List.of(ReservationStatus.PENDING, ReservationStatus.APPROVED))
				|| locks.existsByScheduledDateAndScheduledTime(date, LocalTime.of(16, 0))).isTrue();
		} finally { pool.shutdownNow(); }
	}

	@Test
	void adminCannotCreateReservationAndCannotLockAnOccupiedSlot() {
		assertThatThrownBy(() -> service.createReservation(admin.getId(), request(date, LocalTime.of(15, 0))))
			.isInstanceOf(ReservationAccessDeniedException.class);
		service.createReservation(user.getId(), request(date, LocalTime.of(15, 0)));
		assertThatThrownBy(() -> service.lockSlot(admin.getId(), date, LocalTime.of(15, 0)))
			.isInstanceOf(ReservationSlotConflictException.class);
	}

	private ReservationCreateRequest request(LocalDate date, LocalTime time) {
		return new ReservationCreateRequest(java.util.List.of(ServiceCategory.MATTRESS), date.atTime(time), "주소", "예약자", "01011112222", null);
	}

	private void setRole(Member member, Role role) throws Exception {
		Field field = Member.class.getDeclaredField("role");
		field.setAccessible(true);
		field.set(member, role);
	}
}
