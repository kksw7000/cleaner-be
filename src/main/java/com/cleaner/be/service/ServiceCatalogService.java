package com.cleaner.be.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.cleaner.be.reservation.ServiceCategory;

/** 공개 카탈로그 조회와 ADMIN 상품 변경을 같은 영속 저장소에서 처리합니다. */
@Service
public class ServiceCatalogService {
	private final ServiceRepository repository;
	public ServiceCatalogService(ServiceRepository repository) { this.repository = repository; }

	/** 카테고리가 없으면 전체 카탈로그를, 있으면 해당 카테고리 상품만 조회합니다. */
	@Transactional(readOnly = true)
	public List<ServiceResponse> list(ServiceCategory category) {
		return (category == null ? repository.findAllByOrderByIdAsc() : repository.findByCategoryOrderByIdAsc(category)).stream().map(ServiceResponse::from).toList();
	}

	/** 유효성 검증된 관리 요청을 새 상품으로 저장합니다. */
	@Transactional
	public ServiceResponse create(ServiceRequest request) {
		return ServiceResponse.from(repository.save(new CleaningService(request.name().trim(), request.category(), request.description().trim(), request.price(), request.imageId().trim())));
	}

	/** 대상이 존재하는지 확인한 뒤 상품 값을 변경합니다. */
	@Transactional
	public ServiceResponse update(Long id, ServiceRequest request) {
		CleaningService service = repository.findById(id).orElseThrow(ServiceNotFoundException::new);
		service.update(request.name().trim(), request.category(), request.description().trim(), request.price(), request.imageId().trim());
		return ServiceResponse.from(service);
	}

	/** 선택한 서비스 상품을 영속 저장소에서 삭제합니다. */
	@Transactional
	public void delete(Long id) {
		if (!repository.existsById(id)) throw new ServiceNotFoundException();
		repository.deleteById(id);
	}
}
