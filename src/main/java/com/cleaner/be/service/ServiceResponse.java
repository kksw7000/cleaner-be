package com.cleaner.be.service;

import com.cleaner.be.reservation.ServiceCategory;

/** 서비스 엔티티 내부 구조를 노출하지 않고 공개·관리 화면에서 쓰는 필드를 반환합니다. */
public record ServiceResponse(Long id, String name, ServiceCategory category, String description, long price, String imageId) {
	/** 저장된 상품에서 API 응답을 생성합니다. */
	public static ServiceResponse from(CleaningService service) {
		return new ServiceResponse(service.getId(), service.getName(), service.getCategory(), service.getDescription(), service.getPrice(), service.getImageId());
	}
}
