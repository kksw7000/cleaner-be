package com.cleaner.be.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 대시보드 집계 요청을 받아 도메인 저장소의 실제 수치를 반환합니다. */
@RestController
@RequestMapping("/admin/dashboard")
public class AdminDashboardController {
	private final AdminDashboardService adminDashboardService;

	public AdminDashboardController(AdminDashboardService adminDashboardService) {
		this.adminDashboardService = adminDashboardService;
	}

	/** 인증된 ADMIN만 전체 도메인의 대시보드 집계를 조회하도록 SecurityConfig에서 보호합니다. */
	@GetMapping
	public AdminDashboardResponse getDashboard(@RequestParam(defaultValue = "MONTH") @NotNull DashboardPeriod period) {
		return adminDashboardService.getDashboard(period);
	}
}
