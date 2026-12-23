package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

/** Kakao 프로필을 공통 OAuth 속성으로 변환하고 이메일 검증 누락을 거부하는지 확인합니다. */
class KakaoOAuth2UserServiceTest {

	private OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;
	private KakaoOAuth2UserService userService;
	private OAuth2UserRequest userRequest;
	private OAuth2User kakaoUser;

	/** 외부 Kakao API 호출 없이 사용자 정보 응답을 대역으로 구성합니다. */
	@BeforeEach
	void setUp() {
		delegate = ignored -> kakaoUser;
		userService = new KakaoOAuth2UserService(delegate);
		userRequest = mock(OAuth2UserRequest.class);
	}

	/** Kakao의 숫자 ID와 중첩된 이메일·닉네임을 공통 속성으로 평탄화합니다. */
	@Test
	void mapsVerifiedKakaoProfile() {
		Map<String, Object> profile = Map.of("nickname", "Person");
		Map<String, Object> account = Map.of(
			"email", "person@example.com",
			"is_email_valid", true,
			"is_email_verified", true,
			"profile", profile);
		OAuth2User kakaoUser = new DefaultOAuth2User(List.of(),
			Map.of("id", 123456L, "kakao_account", account), "id");
		this.kakaoUser = kakaoUser;

		OAuth2User result = userService.loadUser(userRequest);

		assertThat(result.getAttributes().get("id")).isEqualTo("123456");
		assertThat(result.getAttributes().get("email")).isEqualTo("person@example.com");
		assertThat(result.getAttributes().get("name")).isEqualTo("Person");
	}

	/** Kakao 계정 이메일이 검증되지 않았으면 내부 계정 생성에 사용할 수 없게 거부합니다. */
	@Test
	void rejectsUnverifiedKakaoEmail() {
		Map<String, Object> profile = Map.of("nickname", "Person");
		Map<String, Object> account = Map.of(
			"email", "person@example.com",
			"is_email_valid", true,
			"is_email_verified", false,
			"profile", profile);
		OAuth2User kakaoUser = new DefaultOAuth2User(List.of(),
			Map.of("id", 123456L, "kakao_account", account), "id");
		this.kakaoUser = kakaoUser;

		assertThatThrownBy(() -> userService.loadUser(userRequest))
			.isInstanceOf(org.springframework.security.oauth2.core.OAuth2AuthenticationException.class);
	}
}
