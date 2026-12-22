package com.cleaner.be.auth;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Google tokeninfo로 Client ID를 검증하고 userinfo로 확인한 회원 정보를 OAuthService에 반환합니다. */
@Component
public class GoogleOAuthTokenVerifier implements OAuthTokenVerifier {

	private static final String GOOGLE_TOKEN_INFO_ENDPOINT = "https://oauth2.googleapis.com/tokeninfo";
	private static final String GOOGLE_USER_INFO_ENDPOINT = "https://openidconnect.googleapis.com/v1/userinfo";

	private final String clientId;
	private final RestClient restClient;

	@Autowired
	public GoogleOAuthTokenVerifier(
		@Value("${google.client-id:}") String clientId) {
		this(clientId, createRestClient());
	}

	GoogleOAuthTokenVerifier(String clientId, RestClient restClient) {
		this.clientId = clientId;
		this.restClient = restClient;
	}

	/** Google 호출이 무기한 대기하지 않도록 연결 및 응답 제한 시간을 공통 적용합니다. */
	private static RestClient createRestClient() {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(5));
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		return RestClient.builder()
			.requestFactory(requestFactory)
			.build();
	}

	/** 정규화된 제공자 이름이 Google일 때만 이 검증기를 선택하게 합니다. */
	@Override
	public boolean supports(String provider) {
		return "google".equals(provider);
	}

	/** Google에 Bearer 토큰을 전달해 계정을 확인하고 이메일 인증이 끝난 사용자만 반환합니다. */
	@Override
	public OAuthUserInfo verify(String accessToken) {
		if (accessToken == null || accessToken.isBlank()) {
			throw new InvalidCredentialsException();
		}
		if (clientId == null || clientId.isBlank()) {
			throw new OAuthProviderUnavailableException();
		}

		GoogleAccessTokenInfo tokenInfo = requestTokenInfo(accessToken);
		if (tokenInfo == null || !tokenInfo.isIssuedFor(clientId)) {
			throw new InvalidCredentialsException();
		}

		GoogleUserInfoResponse userInfo = requestUserInfo(accessToken);

		if (userInfo == null || !userInfo.emailVerified()) {
			throw new InvalidCredentialsException();
		}
		return new OAuthUserInfo(userInfo.sub(), userInfo.email(), userInfo.name());
	}

	/** Google tokeninfo에서 발급 대상 Client ID를 확인해 다른 OAuth 앱의 토큰을 거부합니다. */
	private GoogleAccessTokenInfo requestTokenInfo(String accessToken) {
		try {
			return restClient.get()
				.uri(GOOGLE_TOKEN_INFO_ENDPOINT + "?access_token={accessToken}", accessToken)
				.retrieve()
				.onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
					throw new InvalidCredentialsException();
				})
				.onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
					throw new OAuthProviderUnavailableException();
				})
				.body(GoogleAccessTokenInfo.class);
		} catch (RestClientException exception) {
			throw new OAuthProviderUnavailableException();
		}
	}

	/** Google userinfo로 토큰의 계정과 인증된 이메일·이름을 확인합니다. */
	private GoogleUserInfoResponse requestUserInfo(String accessToken) {
		try {
			return restClient.get()
				.uri(GOOGLE_USER_INFO_ENDPOINT)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.retrieve()
				.onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
					throw new InvalidCredentialsException();
				})
				.onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
					throw new OAuthProviderUnavailableException();
				})
				.body(GoogleUserInfoResponse.class);
		} catch (RestClientException exception) {
			throw new OAuthProviderUnavailableException();
		}
	}

	/** Google tokeninfo 응답에서 설정된 OAuth Client ID와 일치하는 발급 대상을 확인합니다. */
	private record GoogleAccessTokenInfo(
		String audience,
		@JsonProperty("issued_to") String issuedTo,
		String aud,
		String azp
	) {
		/** Google 응답의 지원되는 발급 대상 필드 중 하나가 서버 설정과 일치하는지 확인합니다. */
		private boolean isIssuedFor(String expectedClientId) {
			return expectedClientId.equals(audience) || expectedClientId.equals(issuedTo)
				|| expectedClientId.equals(aud) || expectedClientId.equals(azp);
		}
	}

	/** Google OpenID Connect userinfo 응답에서 회원 식별과 이메일 검증에 필요한 필드만 받습니다. */
	private record GoogleUserInfoResponse(
		String sub,
		String email,
		String name,
		@JsonProperty("email_verified") boolean emailVerified
	) {
	}
}
