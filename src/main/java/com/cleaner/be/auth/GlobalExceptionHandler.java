package com.cleaner.be.auth;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import com.cleaner.be.board.BoardAccessDeniedException;
import com.cleaner.be.board.BoardNotFoundException;
import com.cleaner.be.board.CommentAccessDeniedException;
import com.cleaner.be.board.CommentNotFoundException;
import com.cleaner.be.reservation.ReservationAccessDeniedException;
import com.cleaner.be.reservation.ReservationNotFoundException;
import com.cleaner.be.reservation.ReservationDateUnavailableException;
import com.cleaner.be.reservation.ReservationYearOutOfRangeException;
import com.cleaner.be.reservation.ReservationPastDateException;
import com.cleaner.be.reservation.InvalidReservationTimeException;
import com.cleaner.be.reservation.ReservationSlotConflictException;
import com.cleaner.be.reservation.ReservationCancellationNotAllowedException;
import com.cleaner.be.reservation.ReservationStatusChangeNotAllowedException;
import com.cleaner.be.notification.NotificationNotFoundException;
import com.cleaner.be.service.ServiceNotFoundException;

import jakarta.validation.ConstraintViolationException;

/**
 * Controller가 비즈니스 예외를 HTTP 규격으로 변환하는 공통 경계입니다.
 * 각 도메인은 HTTP 객체에 의존하지 않고 의미 있는 예외만 발생시키며, 이곳에서 일관된 오류 응답을 만듭니다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	/** 요청 본문 검증 실패 시 첫 번째 필드 오류를 클라이언트가 안내할 수 있도록 반환합니다. */
	@ExceptionHandler(MethodArgumentNotValidException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleInvalidRequestBody(MethodArgumentNotValidException exception) {
		String message = exception.getBindingResult().getFieldErrors().stream()
			.findFirst()
			.map(error -> error.getDefaultMessage())
			.orElse("입력값을 확인해 주세요.");
		return Map.of("message", message);
	}

	/** 이메일 중복 예외를 가입 요청의 충돌 상태와 일관된 메시지로 변환합니다. */
	@ExceptionHandler(DuplicateEmailException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleDuplicateEmail() {
		return Map.of("message", "중복된 이메일입니다.");
	}

	/** 이메일이 기존 회원과 일치하면 자동 연결 없이 기존 로그인 방식을 안내합니다. */
	@ExceptionHandler(OAuthEmailAlreadyRegisteredException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleOAuthEmailAlreadyRegistered() {
		return Map.of(
			"code", "OAUTH_EMAIL_EXISTS",
			"message", "이미 가입된 계정입니다. 기존 로그인 방식으로 로그인해 주세요."
		);
	}

	/** 지원하지 않는 제공자 요청을 400으로 반환하고 서버 내부 예외로 오인되지 않게 합니다. */
	@ExceptionHandler(UnsupportedOAuthProviderException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleUnsupportedOAuthProvider() {
		return Map.of("message", "지원하지 않는 로그인 제공자입니다.");
	}

	/** OAuth 설정 누락 또는 Google 장애를 인증 오류와 구분해 재시도 가능한 503으로 반환합니다. */
	@ExceptionHandler(OAuthProviderUnavailableException.class)
	@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
	public Map<String, String> handleOAuthProviderUnavailable() {
		return Map.of("message", "소셜 로그인을 일시적으로 사용할 수 없습니다.");
	}

	/** DB 제약조건 충돌을 일반 메시지로 바꿔 SQL과 내부 스키마 정보를 응답에서 제외합니다. */
	@ExceptionHandler(DataIntegrityViolationException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleDataIntegrityViolation() {
		return Map.of("message", "요청한 정보가 기존 데이터와 충돌합니다.");
	}

	/** 전화번호 중복 예외를 가입 요청의 충돌 상태로 변환합니다. */
	@ExceptionHandler(DuplicatePhoneNumberException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleDuplicatePhoneNumber() {
		return Map.of("message", "이미 가입된 전화번호입니다.");
	}

	/** 자격 증명 오류를 401로 변환해 계정 존재 여부가 오류로 노출되지 않게 합니다. */
	@ExceptionHandler(InvalidCredentialsException.class)
	@ResponseStatus(HttpStatus.UNAUTHORIZED)
	public Map<String, String> handleInvalidCredentials() {
		return Map.of("message", "이메일 또는 비밀번호가 올바르지 않습니다.");
	}

	/** 현재 비밀번호 확인 실패를 입력 오류인 400 응답으로 변환합니다. */
	@ExceptionHandler(InvalidCurrentPasswordException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleInvalidCurrentPassword() {
		return Map.of("message", "현재 비밀번호가 올바르지 않습니다.");
	}

	/** 정지된 계정의 인증 거부 사유를 403 응답으로 전달합니다. */
	@ExceptionHandler(SuspendedMemberException.class)
	@ResponseStatus(HttpStatus.FORBIDDEN)
	public Map<String, String> handleSuspendedMember(SuspendedMemberException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 게시글·댓글·예약·알림 미존재 예외를 공통 404 응답으로 변환합니다. */
	@ExceptionHandler({BoardNotFoundException.class, CommentNotFoundException.class, ReservationNotFoundException.class,
		NotificationNotFoundException.class, ServiceNotFoundException.class})
	@ResponseStatus(HttpStatus.NOT_FOUND)
	public Map<String, String> handleNotFound(RuntimeException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 게시글·댓글·예약 권한 예외를 공통 403 응답으로 변환합니다. */
	@ExceptionHandler({BoardAccessDeniedException.class, CommentAccessDeniedException.class, ReservationAccessDeniedException.class})
	@ResponseStatus(HttpStatus.FORBIDDEN)
	public Map<String, String> handleAccessDenied(RuntimeException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 이미 선택된 날짜의 예약 요청을 409로 변환하여 클라이언트가 다른 날짜를 선택하도록 안내합니다. */
	@ExceptionHandler({ReservationDateUnavailableException.class, ReservationSlotConflictException.class})
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleReservationDateUnavailable(RuntimeException exception) {
		return Map.of("message", exception.getMessage() == null ? "이미 예약되었거나 잠긴 시간대입니다." : exception.getMessage());
	}

	/** 취소할 수 없는 예약 상태를 409로 반환합니다. */
	@ExceptionHandler(ReservationCancellationNotAllowedException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleReservationCancellationNotAllowed(ReservationCancellationNotAllowedException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 완료된 예약의 상태 변경 불가를 409로 반환합니다. */
	@ExceptionHandler(ReservationStatusChangeNotAllowedException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> handleReservationStatusChangeNotAllowed(ReservationStatusChangeNotAllowedException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 허용하지 않는 시간 슬롯을 400으로 변환해 요청값 오류를 안내합니다. */
	@ExceptionHandler(InvalidReservationTimeException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleInvalidReservationTime() {
		return Map.of("message", "예약 가능한 시간대를 선택해 주세요.");
	}

	/** 과거 예약 날짜 요청을 400으로 변환해 클라이언트가 날짜를 다시 선택하도록 안내합니다. */
	@ExceptionHandler(ReservationPastDateException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleReservationPastDate(ReservationPastDateException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** HTTP 파라미터 검증 실패를 400으로 변환해 허용 범위를 벗어난 요청이 서버 오류로 보이지 않게 합니다. */
	@ExceptionHandler(ConstraintViolationException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleConstraintViolation() {
		return Map.of("message", "요청 파라미터가 허용 범위를 벗어났습니다.");
	}

	/** 예약 조회 연도 범위 오류를 400으로 변환해 클라이언트가 허용 범위를 안내받도록 합니다. */
	@ExceptionHandler(ReservationYearOutOfRangeException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> handleReservationYearOutOfRange(ReservationYearOutOfRangeException exception) {
		return Map.of("message", exception.getMessage());
	}

	/** 프레임워크 상태 예외의 내부 reason을 숨기고 요청 상태에 맞는 안전한 문구만 반환합니다. */
	@ExceptionHandler(ResponseStatusException.class)
	public ResponseEntity<Map<String, String>> handleResponseStatusException(ResponseStatusException exception) {
		String message = exception.getStatusCode().is5xxServerError()
			? "서비스를 일시적으로 사용할 수 없습니다."
			: "요청을 처리할 수 없습니다.";
		return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", message));
	}

	/** DB 오류의 클래스만 기록하고 SQL·바인딩 값·개인정보를 로그와 응답에서 제외합니다. */
	@ExceptionHandler(DataAccessException.class)
	@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
	public Map<String, String> handleDatabaseFailure(DataAccessException exception) {
		LOGGER.error("Database request failed. exceptionType={}", exception.getClass().getName());
		return Map.of("message", "요청을 처리할 수 없습니다.");
	}
}
