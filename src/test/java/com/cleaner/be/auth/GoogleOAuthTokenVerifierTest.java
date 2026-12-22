package com.cleaner.be.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Google Access Token의 Client ID 검증과 신뢰 가능한 회원 정보 반환을 확인합니다. */
class GoogleOAuthTokenVerifierTest {

	private MockRestServiceServer server;
	private GoogleOAuthTokenVerifier verifier;

	/** HTTP 요청을 외부 Google 호출 없이 검증할 수 있도록 Client ID와 테스트 RestClient를 구성합니다. */
	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		verifier = new GoogleOAuthTokenVerifier("google-client-id", builder.build());
	}

	/** Google이 확인한 Access Token audience와 userinfo의 인증 이메일을 반환합니다. */
	@Test
	void verifiesGoogleUserInfo() {
		server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?access_token=google-access-token"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess("{\"issued_to\":\"google-client-id\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo("https://openidconnect.googleapis.com/v1/userinfo"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer google-access-token"))
			.andRespond(withSuccess(
				"{\"sub\":\"google-user-1\",\"email\":\"person@example.com\",\"name\":\"Person\",\"email_verified\":true}",
				MediaType.APPLICATION_JSON));

		OAuthUserInfo userInfo = verifier.verify("google-access-token");

		assertEquals("google-user-1", userInfo.providerUserId());
		assertEquals("person@example.com", userInfo.email());
		assertEquals("Person", userInfo.name());
		server.verify();
	}

	/** 다른 OAuth Client ID 앞으로 발급된 토큰은 userinfo 조회 전에 거부합니다. */
	@Test
	void rejectsGoogleTokenIssuedToAnotherClient() {
		server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?access_token=google-access-token"))
			.andRespond(withSuccess("{\"audience\":\"another-client-id\"}", MediaType.APPLICATION_JSON));

		assertThrows(InvalidCredentialsException.class, () -> verifier.verify("google-access-token"));
		server.verify();
	}

	/** Google이 인증하지 않은 이메일은 계정 식별 정보로 인정하지 않습니다. */
	@Test
	void rejectsUnverifiedGoogleEmail() {
		server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?access_token=google-access-token"))
			.andRespond(withSuccess("{\"audience\":\"google-client-id\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo("https://openidconnect.googleapis.com/v1/userinfo"))
			.andRespond(withSuccess(
				"{\"sub\":\"google-user-1\",\"email\":\"person@example.com\",\"name\":\"Person\",\"email_verified\":false}",
				MediaType.APPLICATION_JSON));

		assertThrows(InvalidCredentialsException.class, () -> verifier.verify("google-access-token"));
		server.verify();
	}

	/** 만료·무효 토큰으로 Google이 401을 반환하면 앱 인증 오류로 변환합니다. */
	@Test
	void rejectsInvalidGoogleAccessToken() {
		server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?access_token=invalid-token"))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED));

		assertThrows(InvalidCredentialsException.class, () -> verifier.verify("invalid-token"));
		server.verify();
	}

	/** 빈 토큰은 네트워크 요청 전에 거부하고 이 구현이 Google만 처리하는지 확인합니다. */
	@Test
	void rejectsBlankTokenAndOnlySupportsGoogle() {
		assertTrue(verifier.supports("google"));
		assertFalse(verifier.supports("naver"));
		assertThrows(InvalidCredentialsException.class, () -> verifier.verify(" "));
		server.verify();
	}

	/** Client ID 설정이 없으면 토큰 검증을 시도하지 않고 소셜 로그인을 중단합니다. */
	@Test
	void rejectsMissingClientIdConfiguration() {
		GoogleOAuthTokenVerifier unconfiguredVerifier = new GoogleOAuthTokenVerifier("", RestClient.create());

		assertThrows(OAuthProviderUnavailableException.class,
			() -> unconfiguredVerifier.verify("google-access-token"));
		server.verify();
	}
}
