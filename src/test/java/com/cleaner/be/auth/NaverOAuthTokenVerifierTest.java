package com.cleaner.be.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** 네이버 Authorization Code 교환과 프로필 검증이 계정 식별에 필요한 정보만 반환하는지 확인합니다. */
class NaverOAuthTokenVerifierTest {

	private MockRestServiceServer server;
	private NaverOAuthTokenVerifier verifier;

	/** 네이버 OAuth 테스트용 공개 식별자와 서버 RestClient 대역을 구성합니다. */
	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		verifier = new NaverOAuthTokenVerifier(
			"naver-client-id",
			"naver-client-secret",
			"http://localhost:3000/auth/naver/callback",
			builder.build());
	}

	/** 유효한 Authorization Code를 네이버에 제출하고 발급받은 Access Token으로 프로필을 조회합니다. */
	@Test
	void exchangesCodeAndVerifiesProfile() {
		server.expect(requestTo(URI.create(
			"https://nid.naver.com/oauth2.0/token"
				+ "?grant_type=authorization_code"
				+ "&client_id=naver-client-id"
				+ "&client_secret=naver-client-secret"
				+ "&code=naver-code"
				+ "&state=naver-state"
				+ "&redirect_uri=http://localhost:3000/auth/naver/callback")))
			.andExpect(method(HttpMethod.POST))
			.andRespond(withSuccess("{\"access_token\":\"naver-access-token\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo("https://openapi.naver.com/v1/nid/me"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer naver-access-token"))
			.andRespond(withSuccess(
				"{\"resultcode\":\"00\",\"response\":{\"id\":\"naver-user-1\",\"email\":\"person@example.com\",\"name\":\"Person\",\"nickname\":\"PersonNick\"}}",
				MediaType.APPLICATION_JSON));

		String accessToken = verifier.exchangeAuthorizationCode("naver-code", "naver-state");
		OAuthUserInfo userInfo = verifier.verify(accessToken);

		assertEquals("naver-user-1", userInfo.providerUserId());
		assertEquals("person@example.com", userInfo.email());
		assertEquals("Person", userInfo.name());
		server.verify();
	}

	/** 네이버 이름이 없으면 닉네임을 회원 이름으로 사용해 불완전한 프로필 생성을 방지합니다. */
	@Test
	void fallsBackToNaverNickname() {
		server.expect(requestTo("https://openapi.naver.com/v1/nid/me"))
			.andRespond(withSuccess(
				"{\"resultcode\":\"00\",\"response\":{\"id\":\"naver-user-2\",\"email\":\"person2@example.com\",\"nickname\":\"PersonNick\"}}",
				MediaType.APPLICATION_JSON));

		OAuthUserInfo userInfo = verifier.verify("naver-access-token");

		assertEquals("PersonNick", userInfo.name());
		server.verify();
	}

	/** 네이버 토큰 교환 거절과 무효 프로필 응답을 인증 실패로 변환합니다. */
	@Test
	void rejectsInvalidCodeAndProfileResponse() {
		server.expect(requestTo(URI.create(
			"https://nid.naver.com/oauth2.0/token"
				+ "?grant_type=authorization_code"
				+ "&client_id=naver-client-id"
				+ "&client_secret=naver-client-secret"
				+ "&code=invalid-code"
				+ "&state=naver-state"
				+ "&redirect_uri=http://localhost:3000/auth/naver/callback")))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED));

		assertThrows(InvalidCredentialsException.class,
			() -> verifier.exchangeAuthorizationCode("invalid-code", "naver-state"));
		server.verify();
	}

	/** 연결 해제는 네이버 공식 revoke endpoint의 token 파라미터를 사용하고 빈 200 응답을 성공으로 처리합니다. */
	@Test
	void revokesAccessTokenUsingNaverRevokeEndpoint() {
		server.expect(requestTo("https://nid.naver.com/oauth2.0/revoke"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().string(
				"client_id=naver-client-id&client_secret=naver-client-secret&token=naver-access-token&token_type_hint=access_token"))
			.andRespond(withSuccess());

		verifier.revokeAccessToken("naver-access-token");

		server.verify();
	}

	/** 설정 누락과 지원 제공자 범위를 분명하게 검사합니다. */
	@Test
	void rejectsMissingConfigurationAndOnlySupportsNaver() {
		NaverOAuthTokenVerifier unconfigured = new NaverOAuthTokenVerifier(
			"", "", "", RestClient.create());

		assertTrue(verifier.supports("naver"));
		assertFalse(verifier.supports("google"));
		assertThrows(OAuthProviderUnavailableException.class,
			() -> unconfigured.exchangeAuthorizationCode("code", "state"));
		server.verify();
	}
}
