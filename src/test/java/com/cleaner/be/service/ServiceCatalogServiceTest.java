package com.cleaner.be.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.cleaner.be.reservation.ServiceCategory;

/** 서비스 카탈로그 생성·수정·삭제가 실제 테스트 저장소에 반영되는지 검증합니다. */
@SpringBootTest
class ServiceCatalogServiceTest {
	@Autowired
	private ServiceCatalogService catalogService;

	@Autowired
	private ServiceRepository serviceRepository;

	/** 다른 테스트로 서비스 상품 데이터가 남지 않도록 각 테스트 뒤 저장소를 정리합니다. */
	@AfterEach
	void cleanUp() {
		serviceRepository.deleteAll();
	}

	/** 등록 상품을 조회하고 수정한 값이 영속 상태에 반영된 뒤 삭제되는지 확인합니다. */
	@Test
	void catalogChangesPersistAcrossReads() {
		ServiceRequest create = new ServiceRequest("매트리스 청소", ServiceCategory.MATTRESS, "고온 스팀", 89000, "photo-test");
		ServiceResponse saved = catalogService.create(create);

		assertThat(catalogService.list(null)).extracting(ServiceResponse::id).contains(saved.id());
		ServiceRequest update = new ServiceRequest("매트리스 살균", ServiceCategory.MATTRESS, "살균 포함", 99000, "photo-updated");
		assertThat(catalogService.update(saved.id(), update).price()).isEqualTo(99000);
		assertThat(catalogService.list(ServiceCategory.MATTRESS)).singleElement().extracting(ServiceResponse::name).isEqualTo("매트리스 살균");

		catalogService.delete(saved.id());
		assertThat(catalogService.list(null)).isEmpty();
	}

	@Test
	void missingServiceErrorsHaveAResponseSafeMessage() {
		assertThatThrownBy(() -> catalogService.update(-1L,
			new ServiceRequest("서비스", ServiceCategory.MATTRESS, "설명", 1000, "image")))
			.isInstanceOf(ServiceNotFoundException.class)
			.hasMessage("서비스를 찾을 수 없습니다.");

		assertThatThrownBy(() -> catalogService.delete(-1L))
			.isInstanceOf(ServiceNotFoundException.class)
			.hasMessage("서비스를 찾을 수 없습니다.");
	}
}
