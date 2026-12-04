package com.cleaner.be.admin;

import java.util.Arrays;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cleaner.be.auth.MemberRepository;
import com.cleaner.be.board.BoardRepository;
import com.cleaner.be.reservation.ReservationRepository;
import com.cleaner.be.reservation.ReservationStatus;
import com.cleaner.be.service.ServiceRepository;

/** 관리자 대시보드용 집계를 각 도메인 저장소에서 읽어 제공하며 별도 캐시로 오래된 수치를 만들지 않습니다. */
@Service
public class AdminDashboardService {
	private final MemberRepository memberRepository;
	private final ServiceRepository serviceRepository;
	private final BoardRepository boardRepository;
	private final ReservationRepository reservationRepository;
	private final Clock koreaClock;

	public AdminDashboardService(MemberRepository memberRepository, ServiceRepository serviceRepository,
		BoardRepository boardRepository, ReservationRepository reservationRepository, Clock koreaClock) {
		this.memberRepository = memberRepository;
		this.serviceRepository = serviceRepository;
		this.boardRepository = boardRepository;
		this.reservationRepository = reservationRepository;
		this.koreaClock = koreaClock;
	}

	/** 누적 집계를 유지하면서 한국 날짜 기준 선택 기간의 신규 생성 추이를 함께 반환합니다. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public AdminDashboardResponse getDashboard(DashboardPeriod period) {
		Map<ReservationStatus, Long> allStatusCounts = emptyStatusCounts();
		mergeStatusCounts(allStatusCounts, reservationRepository.countByStatusGrouped());
		DashboardPeriodRange range = DashboardPeriodRange.from(LocalDate.now(koreaClock), period);
		Map<LocalDateTime, Long> membersByBucket = rollUpDailyCounts(toCounts(memberRepository.countCreatedByDay(range.startInclusive(), range.endExclusive())), period);
		Map<LocalDateTime, Long> boardsByBucket = rollUpDailyCounts(toCounts(boardRepository.countCreatedByDay(range.startInclusive(), range.endExclusive())), period);
		Map<LocalDateTime, Long> reservationsByBucket = rollUpDailyCounts(toCounts(reservationRepository.countCreatedByDay(range.startInclusive(), range.endExclusive())), period);
		Map<ReservationStatus, Long> periodStatusCounts = emptyStatusCounts();
		mergeStatusCounts(periodStatusCounts, reservationRepository.countByStatusCreatedAtBetween(range.startInclusive(), range.endExclusive()));

		List<AdminDashboardBucket> buckets = range.bucketStarts().stream().map(start -> new AdminDashboardBucket(start,
			formatBucket(start, period), membersByBucket.getOrDefault(start, 0L), boardsByBucket.getOrDefault(start, 0L),
			reservationsByBucket.getOrDefault(start, 0L))).toList();
		long newMembers = buckets.stream().mapToLong(AdminDashboardBucket::members).sum();
		long newBoards = buckets.stream().mapToLong(AdminDashboardBucket::boards).sum();
		long newReservations = buckets.stream().mapToLong(AdminDashboardBucket::reservations).sum();
		AdminDashboardPeriodResponse periodStatistics = new AdminDashboardPeriodResponse(period, period.label(), "Asia/Seoul",
			range.startInclusive(), range.endExclusive(), newMembers, memberRepository.countByCreatedAtIsNull(), newBoards,
			newReservations, Map.copyOf(periodStatusCounts), buckets);
		return new AdminDashboardResponse(memberRepository.count(), serviceRepository.count(), boardRepository.count(),
			reservationRepository.count(), Map.copyOf(allStatusCounts), periodStatistics);
	}

	/** 과거 취소 enum을 화면과 통계에서 하나의 취소 건수로 합칩니다. */
	private void mergeStatusCounts(Map<ReservationStatus, Long> counts, List<Object[]> rows) {
		for (Object[] row : rows) {
			ReservationStatus rawStatus = (ReservationStatus) row[0];
			ReservationStatus displayStatus = rawStatus == ReservationStatus.CANCELED ? ReservationStatus.CANCELLED : rawStatus;
			counts.merge(displayStatus, ((Number) row[1]).longValue(), Long::sum);
		}
	}

	/** 예약 상태 전체를 0건으로 먼저 채워 집계 결과에 없는 상태도 고정된 계약으로 반환합니다. */
	private Map<ReservationStatus, Long> emptyStatusCounts() {
		return Arrays.stream(ReservationStatus.values())
			.collect(Collectors.toMap(status -> status, status -> 0L));
	}

	/** DB date_trunc 결과를 타입 안전한 지역 시각 키로 변환해 비어 있는 구간과 합칩니다. */
	private Map<LocalDateTime, Long> toCounts(List<Object[]> rows) {
		Map<LocalDateTime, Long> counts = new HashMap<>();
		for (Object[] row : rows) {
			Object databaseDate = row[0];
			LocalDateTime bucketStart;
			if (databaseDate instanceof Timestamp timestamp) {
				bucketStart = timestamp.toLocalDateTime();
			} else if (databaseDate instanceof java.sql.Date date) {
				bucketStart = date.toLocalDate().atStartOfDay();
			} else if (databaseDate instanceof LocalDateTime dateTime) {
				bucketStart = dateTime;
			} else if (databaseDate instanceof LocalDate date) {
				bucketStart = date.atStartOfDay();
			} else {
				throw new IllegalStateException("지원하지 않는 집계 날짜 형식입니다.");
			}
			counts.put(bucketStart, ((Number) row[1]).longValue());
		}
		return counts;
	}

	/** DB의 일별 집계를 선택한 기간의 일·월요일 시작 주·월 초 구간으로 합산합니다. */
	private Map<LocalDateTime, Long> rollUpDailyCounts(Map<LocalDateTime, Long> dailyCounts, DashboardPeriod period) {
		Map<LocalDateTime, Long> rolledUpCounts = new HashMap<>();
		dailyCounts.forEach((day, count) -> {
			LocalDate date = day.toLocalDate();
			LocalDateTime bucketStart = switch (period) {
				case WEEK, MONTH -> date.atStartOfDay();
				case QUARTER -> date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).atStartOfDay();
				case YEAR -> date.withDayOfMonth(1).atStartOfDay();
			};
			rolledUpCounts.merge(bucketStart, count, Long::sum);
		});
		return rolledUpCounts;
	}

	/** 그래프 간격에 맞는 간결한 한국어 날짜 라벨을 생성합니다. */
	private String formatBucket(LocalDateTime start, DashboardPeriod period) {
		DateTimeFormatter formatter = period == DashboardPeriod.YEAR ? DateTimeFormatter.ofPattern("yyyy.MM")
			: DateTimeFormatter.ofPattern("M/d");
		return start.format(formatter);
	}
}
