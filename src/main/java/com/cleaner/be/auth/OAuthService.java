package com.cleaner.be.auth;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/** 소셜 로그인 공통 흐름입니다. 제공자 토큰 또는 OAuth2 Client 정보를 검증하고 회원을 조회하거나 생성합니다. */
@Service
public class OAuthService {
	private final MemberRepository memberRepository;
	private final OAuthIdentityRepository oauthIdentityRepository;
	private final List<OAuthTokenVerifier> tokenVerifiers;
	private final RefreshTokenService refreshTokenService;

	public OAuthService(MemberRepository memberRepository, OAuthIdentityRepository oauthIdentityRepository,
		List<OAuthTokenVerifier> tokenVerifiers,
		RefreshTokenService refreshTokenService) {
		this.memberRepository = memberRepository;
		this.oauthIdentityRepository = oauthIdentityRepository;
		this.tokenVerifiers = tokenVerifiers;
		this.refreshTokenService = refreshTokenService;
	}

	/** 제공자 ID로만 연결 회원을 찾고, 이메일이 기존 회원과 일치하면 자동 연결 없이 가입을 거부합니다. */
	@Transactional
	public IssuedTokens login(String provider, String accessToken) {
		String normalizedProvider = provider.trim().toLowerCase(Locale.ROOT);
		OAuthTokenVerifier verifier = tokenVerifiers.stream().filter(candidate -> candidate.supports(normalizedProvider))
			.findFirst().orElseThrow(UnsupportedOAuthProviderException::new);
		return loginWithUserInfo(normalizedProvider, verifier.verify(accessToken));
	}

	/** OAuth2 Client가 검증한 사용자 정보로 회원 연결과 내부 토큰 발급을 처리합니다. */
	@Transactional
	public IssuedTokens loginWithUserInfo(String provider, OAuthUserInfo userInfo) {
		String normalizedProvider = provider.trim().toLowerCase(Locale.ROOT);
		if (userInfo == null || isBlank(userInfo.providerUserId()) || isBlank(userInfo.email()) || isBlank(userInfo.name())) {
			throw new InvalidCredentialsException();
		}
		String providerUserId = userInfo.providerUserId().trim();
		String normalizedEmail = userInfo.email().trim().toLowerCase(Locale.ROOT);
		String name = userInfo.name().trim();
		if (providerUserId.length() > 100 || normalizedEmail.length() > 50 || name.length() > 30) {
			throw new InvalidCredentialsException();
		}
		Optional<OAuthIdentity> identity = oauthIdentityRepository
			.findByProviderAndProviderUserId(normalizedProvider, providerUserId);
		Member member;
		if (identity.isPresent()) {
			member = identity.get().getMember();
		} else {
			// 이메일은 충돌 확인에만 사용하며 기존 비밀번호 계정이나 다른 소셜 계정에 연결하지 않습니다.
			if (memberRepository.findByEmail(normalizedEmail).isPresent()) {
				throw new OAuthEmailAlreadyRegisteredException();
			}
			member = memberRepository.save(Member.fromOAuth(normalizedEmail, name, normalizedProvider, providerUserId));
			oauthIdentityRepository.save(new OAuthIdentity(member, normalizedProvider, providerUserId));
		}
		if (member.isSuspended()) {
			throw new SuspendedMemberException();
		}
		return refreshTokenService.issueTokens(member);
	}

	/** 제공자 응답에서 null 또는 공백인 필수 식별 정보를 거부해 불완전한 계정을 만들지 않습니다. */
	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
