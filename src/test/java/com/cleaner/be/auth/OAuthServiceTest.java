package com.cleaner.be.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.cleaner.be.auth.dto.TokenResponse;

/** 소셜 계정은 제공자 ID로만 연결하고 이메일 충돌 시 자동 연결하지 않는지 확인합니다. */
class OAuthServiceTest {

	private MemberRepository memberRepository;
	private OAuthIdentityRepository oauthIdentityRepository;
	private OAuthTokenVerifier verifier;
	private RefreshTokenService refreshTokenService;
	private OAuthService oauthService;

	/** 회원 저장소와 제공자 검증기를 대역으로 구성해 외부 OAuth 요청 없이 분기만 검증합니다. */
	@BeforeEach
	void setUp() {
		memberRepository = mock(MemberRepository.class);
		oauthIdentityRepository = mock(OAuthIdentityRepository.class);
		verifier = mock(OAuthTokenVerifier.class);
		refreshTokenService = mock(RefreshTokenService.class);
		oauthService = new OAuthService(memberRepository, oauthIdentityRepository, List.of(verifier), refreshTokenService);
		when(verifier.supports("google")).thenReturn(true);
	}

	/** 인증된 이메일이 기존 회원과 일치하면 신규 계정 생성과 토큰 발급을 중단합니다. */
	@Test
	void rejectsEmailCollisionWithoutLinkingExistingMember() {
		Member existingMember = mock(Member.class);
		when(verifier.verify("provider-token"))
			.thenReturn(new OAuthUserInfo("google-sub-1", " Person@Example.com ", "Person"));
		when(oauthIdentityRepository.findByProviderAndProviderUserId("google", "google-sub-1"))
			.thenReturn(Optional.empty());
		when(memberRepository.findByEmail("person@example.com")).thenReturn(Optional.of(existingMember));

		assertThatThrownBy(() -> oauthService.login(" GOOGLE ", "provider-token"))
			.isInstanceOf(OAuthEmailAlreadyRegisteredException.class);

		verify(memberRepository, never()).save(any(Member.class));
		verify(oauthIdentityRepository, never()).save(any(OAuthIdentity.class));
		verify(refreshTokenService, never()).issueTokens(any(Member.class));
	}

	/** 이메일이 새 계정이면 회원과 제공자 ID를 저장한 뒤 내부 토큰을 발급합니다. */
	@Test
	void createsMemberAndIdentityForNewEmail() {
		Member createdMember = new Member("person@example.com", null, "Person", null);
		IssuedTokens issuedTokens = new IssuedTokens(
			new TokenResponse("access", "Bearer", 1800L, "person@example.com", "Person", Role.USER), "refresh");
		when(verifier.verify("provider-token"))
			.thenReturn(new OAuthUserInfo("google-sub-2", "Person@Example.com", " Person "));
		when(oauthIdentityRepository.findByProviderAndProviderUserId("google", "google-sub-2"))
			.thenReturn(Optional.empty());
		when(memberRepository.findByEmail("person@example.com")).thenReturn(Optional.empty());
		when(memberRepository.save(any(Member.class))).thenReturn(createdMember);
		when(refreshTokenService.issueTokens(createdMember)).thenReturn(issuedTokens);

		assertThat(oauthService.login("google", "provider-token")).isSameAs(issuedTokens);

		verify(oauthIdentityRepository).save(any(OAuthIdentity.class));
		verify(refreshTokenService).issueTokens(createdMember);
	}

	/** 같은 제공자 ID가 다시 오면 이메일 조회나 새 연결 없이 기존 회원으로 로그인합니다. */
	@Test
	void logsInUsingExistingProviderIdentity() {
		Member existingMember = mock(Member.class);
		OAuthIdentity existingIdentity = new OAuthIdentity(existingMember, "google", "google-sub-3");
		IssuedTokens issuedTokens = new IssuedTokens(
			new TokenResponse("access", "Bearer", 1800L, "person@example.com", "Person", Role.USER), "refresh");
		when(verifier.verify("provider-token"))
			.thenReturn(new OAuthUserInfo("google-sub-3", "changed@example.com", "Person"));
		when(oauthIdentityRepository.findByProviderAndProviderUserId("google", "google-sub-3"))
			.thenReturn(Optional.of(existingIdentity));
		when(refreshTokenService.issueTokens(existingMember)).thenReturn(issuedTokens);

		assertThat(oauthService.login("google", "provider-token")).isSameAs(issuedTokens);

		verify(memberRepository, never()).findByEmail(any(String.class));
		verify(oauthIdentityRepository, never()).save(any(OAuthIdentity.class));
	}

	/** OAuth2 Client가 확인한 Kakao 사용자 정보도 기존 회원 연결·토큰 발급 흐름을 재사용합니다. */
	@Test
	void createsMemberFromOAuth2ClientUserInfo() {
		Member createdMember = new Member("person@example.com", null, "Person", null);
		IssuedTokens issuedTokens = new IssuedTokens(
			new TokenResponse("access", "Bearer", 1800L, "person@example.com", "Person", Role.USER), "refresh");
		when(oauthIdentityRepository.findByProviderAndProviderUserId("kakao", "123456"))
			.thenReturn(Optional.empty());
		when(memberRepository.findByEmail("person@example.com")).thenReturn(Optional.empty());
		when(memberRepository.save(any(Member.class))).thenReturn(createdMember);
		when(refreshTokenService.issueTokens(createdMember)).thenReturn(issuedTokens);

		assertThat(oauthService.loginWithUserInfo("kakao",
			new OAuthUserInfo("123456", "Person@Example.com", " Person "))).isSameAs(issuedTokens);

		verify(oauthIdentityRepository).save(any(OAuthIdentity.class));
		verify(refreshTokenService).issueTokens(createdMember);
	}

	/** 회원 컬럼 길이를 넘는 Kakao 프로필은 DB 오류 대신 인증 실패로 거부합니다. */
	@Test
	void rejectsOAuthProfileExceedingMemberColumnLength() {
		String longEmail = "a".repeat(51) + "@example.com";

		assertThatThrownBy(() -> oauthService.loginWithUserInfo("kakao",
			new OAuthUserInfo("123456", longEmail, "Person")))
			.isInstanceOf(InvalidCredentialsException.class);

		verify(memberRepository, never()).save(any(Member.class));
		verify(oauthIdentityRepository, never()).save(any(OAuthIdentity.class));
	}
}
