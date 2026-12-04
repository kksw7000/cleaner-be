package com.cleaner.be.reservation;

/** Past or inactive reservations cannot be cancelled by a member. */
public class ReservationCancellationNotAllowedException extends RuntimeException {
	public ReservationCancellationNotAllowedException() { super("이 예약은 해당 방식으로 취소할 수 없습니다."); }
	public ReservationCancellationNotAllowedException(String message) { super(message); }
}
