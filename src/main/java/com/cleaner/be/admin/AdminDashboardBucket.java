package com.cleaner.be.admin;

import java.time.LocalDateTime;

/** 대시보드 그래프의 시간 구간과 신규 회원·게시글·예약 건수를 나타냅니다. */
public record AdminDashboardBucket(LocalDateTime start, String label, long members, long boards, long reservations) {
}
