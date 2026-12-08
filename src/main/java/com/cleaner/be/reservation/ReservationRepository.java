package com.cleaner.be.reservation;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.time.LocalTime;

import jakarta.persistence.LockModeType;

/** 예약의 저장과 회원별·관리자용 조회를 제공하며, 응답에 필요한 회원 정보를 함께 읽습니다. */
public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	/** 로그인 회원의 예약만 최신 생성순으로 찾아 다른 회원 예약 노출을 막습니다. */
	@EntityGraph(attributePaths = "member")
	List<Reservation> findByMemberIdOrderByCreatedAtDesc(Long memberId);

	/** 관리자가 처리 대상을 페이지 단위로 확인하도록 예약자 정보를 포함해 조회합니다. */
	@EntityGraph(attributePaths = "member")
	Page<Reservation> findAllByOrderByCreatedAtDesc(Pageable pageable);

	/** 관리자 상세 응답에 필요한 예약자 정보를 함께 가져와 지연 조회를 방지합니다. */
	@EntityGraph(attributePaths = "member")
	@Query("select r from Reservation r where r.id = :id")
	java.util.Optional<Reservation> findByIdWithMember(@Param("id") Long id);

	/** 선택한 실제 상태에 해당하는 예약만 페이지 단위로 조회합니다. */
	@EntityGraph(attributePaths = "member")
	Page<Reservation> findByStatusOrderByCreatedAtDesc(ReservationStatus status, Pageable pageable);
	@EntityGraph(attributePaths = "member")
	Page<Reservation> findByStatusInOrderByCreatedAtDesc(Collection<ReservationStatus> statuses, Pageable pageable);

	/** 상태 변경 경쟁을 막기 위해 예약 행을 쓰기 잠금으로 조회합니다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Reservation r where r.id = :id")
	java.util.Optional<Reservation> findByIdForUpdate(@Param("id") Long id);

	/** 대시보드에서 예약 상태별 건수를 그룹 집계합니다. */
	@Query("select r.status, count(r) from Reservation r group by r.status")
	List<Object[]> countByStatusGrouped();

	/** 예약 신청 생성 시각 범위에 해당하는 전체 예약 상태별 건수를 집계합니다. */
	@Query("select r.status, count(r) from Reservation r where r.createdAt >= :startInclusive and r.createdAt < :endExclusive group by r.status")
	List<Object[]> countByStatusCreatedAtBetween(@Param("startInclusive") LocalDateTime startInclusive,
		@Param("endExclusive") LocalDateTime endExclusive);

	/** 예약 신청 생성 시각 범위의 추이를 DB에서 날짜별로 그룹 집계해 데이터 전체를 앱으로 읽지 않게 합니다. */
	@Query(value = "select cast(created_at as date) as bucket_day, count(*) as total from reservations where created_at >= :startInclusive and created_at < :endExclusive group by cast(created_at as date) order by bucket_day", nativeQuery = true)
	List<Object[]> countCreatedByDay(@Param("startInclusive") LocalDateTime startInclusive,
		@Param("endExclusive") LocalDateTime endExclusive);

	/** 달력에 표시할 수 있도록 활성 예약 날짜만 월 범위로 조회하고 개인정보를 반환하지 않습니다. */
	@Query("select r.scheduledDate, r.scheduledTime from Reservation r where r.scheduledDate between :startDate and :endDate and r.status in :statuses")
	List<Object[]> findOccupiedSlotsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate,
		@Param("statuses") Collection<ReservationStatus> statuses);

	/** 날짜와 활성 상태를 함께 검사해 거절·취소된 예약은 달력 마감에서 제외합니다. */
	boolean existsByScheduledDateAndScheduledTimeAndStatusIn(LocalDate scheduledDate, LocalTime scheduledTime, Collection<ReservationStatus> statuses);

	/** 상태가 예약 가능 여부를 차지하는 같은 날짜·시간 슬롯이 있는지 검사합니다. */
	boolean existsByScheduledDateAndScheduledTimeAndStatusInAndIdNot(LocalDate scheduledDate, LocalTime scheduledTime,
		Collection<ReservationStatus> statuses, Long id);
	boolean existsByScheduledDateAndStatusIn(LocalDate scheduledDate, Collection<ReservationStatus> statuses);
}
