package com.cleaner.be.auth;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

/** Kakao 응답의 중첩된 계정 정보를 검증하고 회원 처리에 필요한 표준 속성으로 변환합니다. */
@Service
public class KakaoOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

	private final OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;

	@Autowired
	public KakaoOAuth2UserService() {
		this(new DefaultOAuth2UserService());
	}

	KakaoOAuth2UserService(OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate) {
		this.delegate = delegate;
	}

	/** Spring Security가 가져온 Kakao 프로필에서 고유 ID와 검증된 이메일·닉네임을 확인합니다. */
	@Override
	public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
		OAuth2User kakaoUser = delegate.loadUser(userRequest);
		Map<String, Object> kakaoAttributes = kakaoUser.getAttributes();
		Map<?, ?> account = asMap(kakaoAttributes.get("kakao_account"));
		Map<?, ?> profile = asMap(account.get("profile"));

		String providerUserId = attributeAsString(kakaoAttributes.get("id"));
		String email = attributeAsString(account.get("email"));
		String nickname = attributeAsString(profile.get("nickname"));
		if (isBlank(providerUserId) || isBlank(email) || isBlank(nickname)
			|| !Boolean.TRUE.equals(account.get("is_email_valid"))
			|| !Boolean.TRUE.equals(account.get("is_email_verified"))) {
			throw invalidUserInfo();
		}

		Map<String, Object> attributes = new HashMap<>();
		attributes.put("id", providerUserId);
		attributes.put("email", email);
		attributes.put("name", nickname);
		return new DefaultOAuth2User(kakaoUser.getAuthorities(), attributes, "id");
	}

	/** Kakao 응답에서 object가 아닌 필드는 빈 map으로 처리해 누락된 필수 프로필 정보를 거부합니다. */
	private Map<?, ?> asMap(Object value) {
		return value instanceof Map<?, ?> map ? map : Map.of();
	}

	/** 사용자 ID가 Kakao의 숫자 또는 문자열 형식으로 오더라도 공통 식별자 문자열로 변환합니다. */
	private String attributeAsString(Object value) {
		return value == null ? null : value.toString();
	}

	/** 사용자 식별 정보 또는 Kakao 이메일 검증이 누락된 응답을 인증 오류로 변환합니다. */
	private OAuth2AuthenticationException invalidUserInfo() {
		return new OAuth2AuthenticationException(
			new OAuth2Error("invalid_user_info"),
			"Kakao did not return a verified email and profile");
	}

	/** 필수 사용자 정보가 null이거나 공백뿐인지 확인합니다. */
	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
