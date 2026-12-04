package com.cleaner.be.reservation;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 테스트 DB와 초기 환경에도 트랜잭션 직렬화용 guard row를 준비합니다. */
@Component
public class ReservationSlotGuardInitializer implements ApplicationRunner {
	private final ReservationSlotGuardRepository repository;

	public ReservationSlotGuardInitializer(ReservationSlotGuardRepository repository) {
		this.repository = repository;
	}

	@Override
	public void run(ApplicationArguments args) {
		repository.findById(1L).orElseGet(() -> repository.save(new ReservationSlotGuard(1L)));
	}
}
