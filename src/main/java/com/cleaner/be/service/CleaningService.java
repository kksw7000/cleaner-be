package com.cleaner.be.service;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import com.cleaner.be.reservation.ServiceCategory;

/** 관리자가 편집하고 공개 서비스 화면이 조회하는 서비스 상품 영속 데이터입니다. */
@Entity
@Table(name = "services")
public class CleaningService {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(nullable = false, length = 100)
	private String name;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ServiceCategory category;
	@Column(nullable = false, columnDefinition = "TEXT")
	private String description;
	@Column(nullable = false)
	private long price;
	@Column(nullable = false, length = 100)
	private String imageId;

	protected CleaningService() { }

	public CleaningService(String name, ServiceCategory category, String description, long price, String imageId) {
		update(name, category, description, price, imageId);
	}

	/** 검증된 요청 값으로 상품 정보를 갱신하고 이미지 키는 기존 카탈로그 값을 보존합니다. */
	public void update(String name, ServiceCategory category, String description, long price, String imageId) {
		this.name = name;
		this.category = category;
		this.description = description;
		this.price = price;
		this.imageId = imageId;
	}

	public Long getId() { return id; }
	public String getName() { return name; }
	public ServiceCategory getCategory() { return category; }
	public String getDescription() { return description; }
	public long getPrice() { return price; }
	public String getImageId() { return imageId; }
}
