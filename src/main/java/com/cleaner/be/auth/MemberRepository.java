package com.cleaner.be.auth;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 회원 영속화와 가입·로그인·소셜 계정 연결에 필요한 조건 조회를 제공합니다. */
public interface MemberRepository extends JpaRepository<Member, Long> {
	List<Member> findAllByRole(Role role);

	/** 공백과 대소문자를 정규화한 이메일을 조회해 중복 계정과 자동 연결을 방지합니다. */
	@Query("select member from Member member where lower(trim(member.email)) = :email")
	Optional<Member> findByEmail(@Param("email") String email);

	/** 가입·프로필 수정 시 전화번호 중복을 확인합니다. */
	Optional<Member> findByPhoneNumber(String phoneNumber);

	/** 관리자 검색어를 이메일·이름·전화번호에 적용해 페이지 단위로 회원을 찾습니다. */
	Page<Member> findByEmailContainingIgnoreCaseOrNameContainingIgnoreCaseOrPhoneNumberContaining(String email, String name,
		String phoneNumber, Pageable pageable);

	/** 가입 시각 범위에 해당하는 신규 회원 수를 집계합니다. */
	long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(LocalDateTime startInclusive, LocalDateTime endExclusive);

	/** 해당 기간의 가입 건수를 DB에서 날짜별로 그룹 집계해 데이터 전체를 앱으로 읽지 않게 합니다. */
	@org.springframework.data.jpa.repository.Query(value = "select cast(created_at as date) as bucket_day, count(*) as total from members where created_at >= :startInclusive and created_at < :endExclusive group by cast(created_at as date) order by bucket_day", nativeQuery = true)
	List<Object[]> countCreatedByDay(@org.springframework.data.repository.query.Param("startInclusive") LocalDateTime startInclusive,
		@org.springframework.data.repository.query.Param("endExclusive") LocalDateTime endExclusive);

	/** 가입 시각 이력이 없어 기간 통계 대상에서 제외되는 기존 회원 수를 집계합니다. */
	long countByCreatedAtIsNull();
}
