package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.core.MethodParameter;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import com.cleaner.be.auth.dto.SignupRequest;

class GlobalExceptionHandlerTest {

	@Test
	void validationFailureReturnsTheFieldReason() throws NoSuchMethodException {
		BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new SignupRequest(
			"member@example.com", "password", "사용자", "010-1234-5678"), "signupRequest");
		bindingResult.addError(new FieldError("signupRequest", "password", "비밀번호에는 특수문자를 최소 1개 이상 포함해야 합니다."));
		MethodParameter parameter = new MethodParameter(
			AuthController.class.getMethod("signup", SignupRequest.class), 0);
		MethodArgumentNotValidException exception = new MethodArgumentNotValidException(parameter, bindingResult);

		assertThat(new GlobalExceptionHandler().handleInvalidRequestBody(exception))
			.containsEntry("message", "비밀번호에는 특수문자를 최소 1개 이상 포함해야 합니다.");
	}

	/** 소셜 이메일 충돌은 이메일 값을 노출하지 않고 기존 로그인 방식을 안내합니다. */
	@Test
	void oauthEmailCollisionReturnsSafeActionableMessage() {
		assertThat(new GlobalExceptionHandler().handleOAuthEmailAlreadyRegistered())
			.containsEntry("code", "OAUTH_EMAIL_EXISTS")
			.containsEntry("message", "이미 가입된 계정입니다. 기존 로그인 방식으로 로그인해 주세요.");
	}

	/** 내부 DB 오류의 메시지나 SQL이 API 응답으로 전달되지 않는지 확인합니다. */
	@Test
	void dataIntegrityFailureDoesNotExposeDatabaseDetails() {
		assertThat(new GlobalExceptionHandler().handleDataIntegrityViolation())
			.containsEntry("message", "요청한 정보가 기존 데이터와 충돌합니다.")
			.doesNotContainValue("duplicate key value violates unique constraint");
	}

	/** DB 오류에 포함된 예외 메시지나 SQL을 응답에 포함하지 않는지 확인합니다. */
	@Test
	void databaseFailureReturnsGenericMessage() {
		assertThat(new GlobalExceptionHandler().handleDatabaseFailure(
			new DataAccessResourceFailureException("sensitive SQL or personal data")))
			.containsEntry("message", "요청을 처리할 수 없습니다.")
			.doesNotContainValue("sensitive SQL or personal data");
	}
}
