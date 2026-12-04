package com.cleaner.be.service;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import com.cleaner.be.reservation.ServiceCategory;

/** 공개 화면과 관리자 화면에 정렬된 상품 카탈로그를 제공합니다. */
public interface ServiceRepository extends JpaRepository<CleaningService, Long> {
	/** 공개 카탈로그 순서를 이름 오름차순으로 고정해 새로고침 후에도 일관되게 표시합니다. */
	List<CleaningService> findAllByOrderByIdAsc();
	/** 선택 분류만 공개 카테고리 화면에 반환합니다. */
	List<CleaningService> findByCategoryOrderByIdAsc(ServiceCategory category);
}
