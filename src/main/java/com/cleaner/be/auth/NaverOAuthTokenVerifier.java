package com.cleaner.be.auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 네이버 Authorization Code를 서버에서 토큰으로 교환하고 검증된 프로필을 OAuthService에 반환합니다. */
@Component
public class NaverOAuthTokenVerifier implements OAuthTokenVerifier {

	private static final String NAVER_TOKEN_ENDPOINT = "https://nid.naver.com/oauth2.0/token";
	private static final String NAVER_PROFILE_ENDPOINT = "https://openapi.naver.com/v1/nid/me";

	private final String clientId;
	private final String clientSecret;
	private final String redirectUri;
	private final RestClient restClient;

	@Autowired
	public NaverOAuthTokenVerifier(
		@Value("${naver.client-id:}") String clientId,
		@Value("${naver.client-secret:}") String clientSecret,
		@Value("${naver.redirect-uri:}") String redirectUri) {
		this(clientId, clientSecret, redirectUri, createRestClient());
	}

	NaverOAuthTokenVerifier(String clientId, String clientSecret, String redirectUri, RestClient restClient) {
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.redirectUri = redirectUri;
		this.restClient = restClient;
	}

	/** 네이버 전용 검증기를 현재 제공자 이름과 정확히 일치시켜 다른 소셜 로그인과 충돌하지 않게 합니다. */
	private static RestClient createRestClient() {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(5));
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		return RestClient.builder().requestFactory(requestFactory).build();
	}

	/** 정규화된 제공자 이름이 네이버일 때만 이 검증기를 선택하게 합니다. */
	@Override
	public boolean supports(String provider) {
		return "naver".equals(provider);
	}

	/** 네이버가 발급한 Access Token으로 프로필을 조회해 필수 식별 정보만 OAuthService에 전달합니다. */
	@Override
	public OAuthUserInfo verify(String accessToken) {
		if (accessToken == null || accessToken.isBlank()) {
			throw new InvalidCredentialsException();
		}

		NaverProfileEnvelope envelope = requestProfile(accessToken);
		if (envelope == null || !"00".equals(envelope.resultCode()) || envelope.response() == null) {
			throw new InvalidCredentialsException();
		}

		NaverProfile profile = envelope.response();
		String name = profile.name();
		if (name == null || name.isBlank()) {
			name = profile.nickname();
		}
		return new OAuthUserInfo(profile.id(), profile.email(), name);
	}

	/** Authorization Code를 서버가 네이버에 제출해 Client Secret이 브라우저에 노출되지 않도록 합니다. */
	public String exchangeAuthorizationCode(String code, String state) {
		if (isBlank(clientId) || isBlank(clientSecret) || isBlank(redirectUri)
			|| isBlank(code) || isBlank(state)) {
			throw new OAuthProviderUnavailableException();
		}

		try {
			NaverTokenResponse token = restClient.post()
				.uri(uriBuilder -> uriBuilder
					.scheme("https")
					.host("nid.naver.com")
					.path("/oauth2.0/token")
					.queryParam("grant_type", "authorization_code")
					.queryParam("client_id", clientId)
					.queryParam("client_secret", clientSecret)
					.queryParam("code", code)
					.queryParam("state", state)
					.queryParam("redirect_uri", redirectUri)
					.build())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.retrieve()
				.onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
					throw new InvalidCredentialsException();
				})
				.onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
					throw new OAuthProviderUnavailableException();
				})
				.body(NaverTokenResponse.class);

			if (token == null || isBlank(token.accessToken())) {
				throw new InvalidCredentialsException();
			}
			return token.accessToken();
		} catch (RestClientException exception) {
			throw new OAuthProviderUnavailableException();
		}
	}

	/** 네이버 발급 토큰을 네이버 서버에서 직접 폐기해 앱 연결을 해제하고 이후 계정 재사용을 막습니다. */
	public void revokeAccessToken(String accessToken) {
		if (isBlank(accessToken) || isBlank(clientId) || isBlank(clientSecret)) {
			throw new OAuthProviderUnavailableException();
		}
		try {
			NaverRevokeResponse response = restClient.post()
				.uri(uriBuilder -> uriBuilder
					.scheme("https")
					.host("nid.naver.com")
					.path("/oauth2.0/token")
					.queryParam("grant_type", "delete")
					.queryParam("client_id", clientId)
					.queryParam("client_secret", clientSecret)
					.queryParam("access_token", accessToken)
					.queryParam("service_provider", "NAVER")
					.build())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.retrieve()
				.onStatus(HttpStatusCode::is4xxClientError, (request, httpResponse) -> {
					throw new InvalidCredentialsException();
				})
				.onStatus(HttpStatusCode::is5xxServerError, (request, httpResponse) -> {
					throw new OAuthProviderUnavailableException();
				})
				.body(NaverRevokeResponse.class);
			if (response == null || !"success".equalsIgnoreCase(response.result())) {
				throw new InvalidCredentialsException();
			}
		} catch (RestClientException exception) {
			throw new OAuthProviderUnavailableException();
		}
	}

	/** Bearer Access Token으로 네이버 프로필을 조회하고 거부·외부 장애를 인증 단계별 예외로 분리합니다. */
	private NaverProfileEnvelope requestProfile(String accessToken) {
		try {
			return restClient.get()
				.uri(NAVER_PROFILE_ENDPOINT)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.retrieve()
				.onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
					throw new InvalidCredentialsException();
				})
				.onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
					throw new OAuthProviderUnavailableException();
				})
				.body(NaverProfileEnvelope.class);
		} catch (RestClientException exception) {
			throw new OAuthProviderUnavailableException();
		}
	}

	/** 설정 누락과 필수 요청값을 네트워크 호출 전에 명확하게 판별합니다. */
	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	/** 네이버 토큰 응답에서 백엔드 로그인에 필요한 Access Token만 받습니다. */
	private record NaverTokenResponse(@JsonProperty("access_token") String accessToken) {
	}

	/** 네이버 연결 해제 결과에서 성공 여부만 계정 삭제 판단에 사용합니다. */
	private record NaverRevokeResponse(String result) {
	}

	/** 네이버 프로필 API의 공통 결과 코드와 실제 사용자 객체를 받습니다. */
	private record NaverProfileEnvelope(@JsonProperty("resultcode") String resultCode, String message,
		NaverProfile response) {
	}

	/** 네이버 고유 사용자 ID와 회원 생성에 필요한 이메일·이름 필드만 받습니다. */
	private record NaverProfile(String id, String email, String name, String nickname) {
	}
}
