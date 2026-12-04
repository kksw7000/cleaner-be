package com.cleaner.be.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import com.cleaner.be.reservation.ServiceCategory;

/** 공개 서비스 조회와 /admin/services 관리 API를 제공하며 관리자 쓰기는 SecurityConfig에서 권한을 검사합니다. */
@RestController
@Validated
public class ServiceCatalogController {
	private final ServiceCatalogService service;
	public ServiceCatalogController(ServiceCatalogService service) { this.service = service; }

	/** 공개 화면의 전체 또는 카테고리별 상품 카탈로그를 반환합니다. */
	@GetMapping("/api/services")
	public List<ServiceResponse> list(@RequestParam(required = false) ServiceCategory category) { return service.list(category); }

	/** ADMIN 권한이 필요한 상품 생성을 처리합니다. */
	@PostMapping("/admin/services")
	@ResponseStatus(HttpStatus.CREATED)
	public ServiceResponse create(@Valid @RequestBody ServiceRequest request) { return service.create(request); }

	/** ADMIN 권한이 필요한 상품 수정을 처리합니다. */
	@PutMapping("/admin/services/{id}")
	public ServiceResponse update(@PathVariable Long id, @Valid @RequestBody ServiceRequest request) { return service.update(id, request); }

	/** ADMIN 권한이 필요한 상품 삭제를 처리합니다. */
	@DeleteMapping("/admin/services/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) { service.delete(id); }
}
