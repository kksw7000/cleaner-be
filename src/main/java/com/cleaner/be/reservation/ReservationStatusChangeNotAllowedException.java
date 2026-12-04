package com.cleaner.be.reservation;

/** 완료된 예약의 상태가 다시 진행 상태로 바뀌지 않도록 막습니다. */
public class ReservationStatusChangeNotAllowedException extends RuntimeException {
	public ReservationStatusChangeNotAllowedException() {
		super("청소 완료된 예약은 삭제만 할 수 있습니다.");
	}
}
