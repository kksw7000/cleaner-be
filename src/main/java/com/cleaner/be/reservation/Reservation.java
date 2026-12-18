package com.cleaner.be.reservation;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.hibernate.annotations.BatchSize;

import com.cleaner.be.auth.Member;
import com.cleaner.be.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 회원의 청소 요청과 관리자가 처리할 상태를 보관하며, 예약자는 회원 엔티티로 연결합니다. */
@Entity
@Table(name = "reservations")
public class Reservation extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ElementCollection
	@CollectionTable(name = "reservation_service_categories",
		joinColumns = @JoinColumn(name = "reservation_id"),
		uniqueConstraints = @UniqueConstraint(name = "uk_reservation_service_categories_category",
			columnNames = { "reservation_id", "service_category" }))
	@BatchSize(size = 32)
	@OrderColumn(name = "category_order")
	@Column(name = "service_category", nullable = false, length = 30)
	@Enumerated(EnumType.STRING)
	private List<ServiceCategory> serviceCategories = new ArrayList<>();

	@Column(nullable = false)
	private LocalDateTime scheduledAt;

	@Column(nullable = false)
	private LocalDate scheduledDate;

	@Column(name = "scheduled_time", nullable = false)
	private LocalTime scheduledTime;

	@Column(nullable = false, length = 511)
	private String address;

	@Column(name = "zonecode", length = 10)
	private String zonecode;

	@Column(name = "road_address", length = 255)
	private String roadAddress;

	@Column(name = "jibun_address", length = 255)
	private String jibunAddress;

	@Column(name = "detail_address", length = 255)
	private String detailAddress;

	@Column(name = "parking_available")
	private Boolean parkingAvailable;

	@Column(nullable = false, length = 30)
	private String contactName;

	@Column(nullable = false, length = 20)
	private String contactPhone;

	@Column(columnDefinition = "TEXT")
	private String requestNote;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ReservationStatus status = ReservationStatus.PENDING;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Member member;

	protected Reservation() {
	}

	/** 새 예약을 즉시 확정 상태로 저장해 승인 대기 단계를 없앱니다. */
	public Reservation(List<ServiceCategory> serviceCategories, LocalDateTime scheduledAt, String address, String zonecode,
		String roadAddress, String jibunAddress, String detailAddress, Boolean parkingAvailable, String contactName,
		String contactPhone, String requestNote, Member member) {
		this.serviceCategories = new ArrayList<>(new LinkedHashSet<>(serviceCategories));
		this.scheduledAt = scheduledAt;
		this.scheduledDate = scheduledAt.toLocalDate();
		this.scheduledTime = scheduledAt.toLocalTime();
		this.address = address;
		this.zonecode = zonecode;
		this.roadAddress = roadAddress;
		this.jibunAddress = jibunAddress;
		this.detailAddress = detailAddress;
		this.parkingAvailable = parkingAvailable;
		this.contactName = contactName;
		this.contactPhone = contactPhone;
		this.requestNote = requestNote;
		this.member = member;
		this.status = ReservationStatus.APPROVED;
	}

	/** 기존 내부 호출도 새 주소 필드가 없는 예약으로 계속 생성할 수 있게 유지합니다. */
	public Reservation(List<ServiceCategory> serviceCategories, LocalDateTime scheduledAt, String address, String contactName,
		String contactPhone, String requestNote, Member member) {
		this(serviceCategories, scheduledAt, address, null, null, null, null, null, contactName, contactPhone, requestNote, member);
	}

	/** 기존 단일 서비스 호출도 한 항목 예약으로 계속 처리합니다. */
	public Reservation(ServiceCategory serviceCategory, LocalDateTime scheduledAt, String address, String contactName,
		String contactPhone, String requestNote, Member member) {
		this(List.of(serviceCategory), scheduledAt, address, contactName, contactPhone, requestNote, member);
	}

	public Long getId() { return id; }
	public List<ServiceCategory> getServiceCategories() { return serviceCategories; }
	public LocalDateTime getScheduledAt() { return scheduledAt; }
	public LocalDate getScheduledDate() { return scheduledDate; }
	public LocalTime getScheduledTime() { return scheduledTime; }
	public String getAddress() { return address; }
	public String getZonecode() { return zonecode; }
	public String getRoadAddress() { return roadAddress; }
	public String getJibunAddress() { return jibunAddress; }
	public String getDetailAddress() { return detailAddress; }
	public Boolean getParkingAvailable() { return parkingAvailable; }
	public String getContactName() { return contactName; }
	public String getContactPhone() { return contactPhone; }
	public String getRequestNote() { return requestNote; }
	public ReservationStatus getStatus() { return status; }
	public Member getMember() { return member; }

	/** 관리자만 검증된 상태를 전달해 예약 진행 상태가 임의로 바뀌지 않도록 합니다. */
	public void updateStatus(ReservationStatus status) {
		this.status = status;
	}
}
