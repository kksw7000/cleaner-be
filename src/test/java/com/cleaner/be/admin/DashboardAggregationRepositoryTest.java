package com.cleaner.be.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.cleaner.be.auth.Member;
import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.board.Board;
import com.cleaner.be.board.BoardRepository;
import com.cleaner.be.reservation.Reservation;
import com.cleaner.be.reservation.ReservationRepository;
import com.cleaner.be.reservation.ReservationStatus;
import com.cleaner.be.reservation.ServiceCategory;
import com.cleaner.be.service.ServiceRepository;

/** DB 그룹 집계가 양 끝 경계와 예약 상태를 실제 쿼리에서 지키는지 검증합니다. */
@SpringBootTest
class DashboardAggregationRepositoryTest {
	private static final LocalDateTime START = LocalDateTime.of(2024, 1, 1, 0, 0);
	private static final LocalDateTime END = LocalDateTime.of(2024, 4, 1, 0, 0);

	@Autowired private MemberRepository memberRepository;
	@Autowired private BoardRepository boardRepository;
	@Autowired private ReservationRepository reservationRepository;
	@Autowired private ServiceRepository serviceRepository;
	@Autowired private JdbcTemplate jdbcTemplate;

	/** 집계 테스트가 다른 Spring 통합 테스트의 회원 데이터에 영향을 주지 않도록 관계 순서대로 정리합니다. */
	@AfterEach
	void cleanUp() {
		reservationRepository.deleteAll();
		boardRepository.deleteAll();
		memberRepository.deleteAll();
	}

	/** 시작 시각은 포함하고 종료 시각은 제외하며 일별 빈 구간과 예약 상태를 구분합니다. */
	@Test
	void groupsCreatedRecordsWithinInclusiveExclusiveRange() {
		Member firstMember = createMember("first@example.com", "01011111111", START);
		Member secondMember = createMember("second@example.com", "01022222222", START.plusDays(1).plusHours(4));
		Member endMember = createMember("end@example.com", "01033333333", END);
		createMember("legacy@example.com", "01044444444", null);

		assertThat(memberRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(START, END)).isEqualTo(2);
		List<Object[]> memberBuckets = memberRepository.countCreatedByDay(START, END);
		assertThat(memberBuckets).hasSize(2);
		assertThat(memberRepository.countByCreatedAtIsNull()).isEqualTo(1);

		Board board = boardRepository.save(new Board("test", "body", false, firstMember));
		setCreatedAt("boards", board.getId(), START);
		assertThat(boardRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(START, END)).isEqualTo(1);
		assertThat(boardRepository.countCreatedByDay(START, END)).hasSize(1);

		Reservation pending = createReservation(firstMember, START, ReservationStatus.PENDING);
		createReservation(secondMember, START.plusDays(1).plusHours(4), ReservationStatus.APPROVED);
		createReservation(secondMember, START.plusDays(2).plusHours(4), ReservationStatus.CANCELED);
		createReservation(endMember, END, ReservationStatus.REJECTED);
		List<Object[]> statusCounts = reservationRepository.countByStatusCreatedAtBetween(START, END);
		assertThat(statusCounts).extracting(row -> row[0]).containsExactlyInAnyOrder(ReservationStatus.PENDING, ReservationStatus.APPROVED, ReservationStatus.CANCELED);
		assertThat(reservationRepository.countCreatedByDay(START, END)).hasSize(3);
		assertThat(pending.getId()).isNotNull();

		Clock fixedKoreaClock = Clock.fixed(Instant.parse("2024-03-31T03:00:00Z"), ZoneId.of("Asia/Seoul"));
		AdminDashboardResponse response = new AdminDashboardService(memberRepository, serviceRepository, boardRepository,
			reservationRepository, fixedKoreaClock).getDashboard(DashboardPeriod.QUARTER);
		assertThat(response.members()).isEqualTo(4);
		assertThat(response.services()).isEqualTo(serviceRepository.count());
		assertThat(response.boards()).isEqualTo(1);
		assertThat(response.reservations()).isEqualTo(4);
		assertThat(response.reservationsByStatus()).containsEntry(ReservationStatus.PENDING, 1L)
			.containsEntry(ReservationStatus.APPROVED, 1L).containsEntry(ReservationStatus.REJECTED, 1L)
			.containsEntry(ReservationStatus.CANCELLED, 1L).containsEntry(ReservationStatus.CANCELED, 0L);
		assertThat(response.periodStatistics().members()).isEqualTo(2);
		assertThat(response.periodStatistics().membersWithoutCreatedAt()).isEqualTo(1);
		assertThat(response.periodStatistics().boards()).isEqualTo(1);
		assertThat(response.periodStatistics().reservations()).isEqualTo(3);
		assertThat(response.periodStatistics().reservationsByStatus())
			.containsEntry(ReservationStatus.PENDING, 1L).containsEntry(ReservationStatus.APPROVED, 1L)
			.containsEntry(ReservationStatus.REJECTED, 0L).containsEntry(ReservationStatus.CANCELLED, 1L)
			.containsEntry(ReservationStatus.CANCELED, 0L);
		assertThat(response.periodStatistics().buckets()).hasSize(14)
			.anySatisfy(bucket -> {
				assertThat(bucket.start()).isEqualTo(LocalDateTime.of(2024, 1, 8, 0, 0));
				assertThat(bucket.members()).isZero();
				assertThat(bucket.boards()).isZero();
				assertThat(bucket.reservations()).isZero();
			});
	}

	/** 테스트에 필요한 회원을 생성하고 지정한 시각 또는 레거시 NULL 가입 시각을 DB에 고정합니다. */
	private Member createMember(String email, String phone, LocalDateTime createdAt) {
		Member member = memberRepository.save(new Member(email, "encoded", email, phone));
		setCreatedAt("members", member.getId(), createdAt);
		return member;
	}

	/** 예약 상태와 신청 시각을 저장해 기간별 상태 집계의 대상 데이터를 구성합니다. */
	private Reservation createReservation(Member member, LocalDateTime createdAt, ReservationStatus status) {
		Reservation reservation = new Reservation(ServiceCategory.MATTRESS, createdAt, "address", "name", "01012345678", null, member);
		reservation.updateStatus(status);
		Reservation saved = reservationRepository.save(reservation);
		setCreatedAt("reservations", saved.getId(), createdAt);
		return saved;
	}

	/** 테이블별 생성 시각을 고정해 테스트 결과가 실행 시각에 좌우되지 않게 합니다. */
	private void setCreatedAt(String table, Long id, LocalDateTime createdAt) {
		jdbcTemplate.update("UPDATE " + table + " SET created_at = ? WHERE id = ?", createdAt == null ? null : Timestamp.valueOf(createdAt), id);
	}
}
