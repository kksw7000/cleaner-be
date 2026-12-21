# OAuthService 학습 가이드

> 원본: [OAuthService.java](../../src/main/java/com/cleaner/be/auth/OAuthService.java)

## 1. 역할·레이어·작성 이유·사용 시점

OAuth 제공자 토큰을 검증하고 회원을 찾거나 생성한 뒤 내부 JWT를 발급하는 공통 서비스입니다.

## 2. 전체 원본 코드

아래 코드는 현재 Java 원본을 생략 없이 그대로 수록했습니다.

```java
package com.cleaner.be.auth;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/** 소셜 로그인 공통 흐름입니다. 제공자 토큰을 검증하고 회원을 조회하거나 생성합니다. */
@Service
public class OAuthService {
	private final MemberRepository memberRepository;
	private final OAuthIdentityRepository oauthIdentityRepository;
	private final List<OAuthTokenVerifier> tokenVerifiers;
	private final RefreshTokenService refreshTokenService;

	public OAuthService(MemberRepository memberRepository, OAuthIdentityRepository oauthIdentityRepository,
		List<OAuthTokenVerifier> tokenVerifiers, RefreshTokenService refreshTokenService) {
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
		OAuthUserInfo userInfo = verifier.verify(accessToken);
		if (userInfo == null || isBlank(userInfo.providerUserId()) || isBlank(userInfo.email()) || isBlank(userInfo.name())) {
			throw new InvalidCredentialsException();
		}
		String normalizedEmail = userInfo.email().trim().toLowerCase(Locale.ROOT);
		Optional<OAuthIdentity> identity = oauthIdentityRepository
			.findByProviderAndProviderUserId(normalizedProvider, userInfo.providerUserId());
		Member member;
		if (identity.isPresent()) {
			member = identity.get().getMember();
		} else {
			// 이메일은 충돌 확인에만 사용하며 기존 비밀번호 계정이나 다른 소셜 계정에 연결하지 않습니다.
			if (memberRepository.findByEmail(normalizedEmail).isPresent()) {
				throw new OAuthEmailAlreadyRegisteredException();
			}
			member = memberRepository.save(Member.fromOAuth(normalizedEmail, userInfo.name().trim(), normalizedProvider,
				userInfo.providerUserId()));
			oauthIdentityRepository.save(new OAuthIdentity(member, normalizedProvider, userInfo.providerUserId()));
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
```

## 3. 줄별 구성과 문법 읽기

`MemberRepository`, `OAuthIdentityRepository`, `List<OAuthTokenVerifier>`, `RefreshTokenService`를 생성자 주입합니다. provider는 `Locale.ROOT`로 정규화한 뒤 지원 verifier를 선택합니다. 검증 사용자 정보가 null/blank면 거부합니다. 제공자 ID로 연결 회원을 먼저 조회하고, 처음 보는 ID의 이메일이 이미 사용 중이면 충돌 예외를 반환합니다. 새 이메일일 때만 회원과 제공자 identity를 함께 저장합니다.

## 4. 메서드별 목적·입력·처리 순서·호출·결과·예외

생성자: 회원·identity 저장소, 제공자 검증기 목록, refresh token 서비스를 저장합니다. `login(provider,accessToken)`: provider 정규화→지원 verifier 선택→제공자 토큰 검증→필수 정보 확인→provider ID 조회→기존 이메일 충돌 거부 또는 회원과 identity 생성→정지 계정 검사→`RefreshTokenService`를 통한 내부 토큰 발급 순으로 처리합니다. `isBlank(String)`: null 또는 공백 값을 거부하기 위한 보조 메서드입니다.

## 5. 실제 실행 흐름

Controller에서 provider/token 수신→검증 구현 선택→신뢰 사용자 정보 얻기→provider ID 조회→이메일 충돌이면 자동 연결을 거부하거나 신규 회원과 identity 생성→정지 차단→내부 토큰 세션 발급 순입니다.

## 6. 확인된 관계와 추론의 구분

확인: `OAuthIdentityRepository`가 provider와 provider ID로 기존 identity를 조회하고, `MemberRepository`는 이메일을 정규화해 기존 계정 충돌을 확인합니다. `GoogleOAuthTokenVerifier`가 Google 토큰의 Client ID와 userinfo를 확인합니다. 이메일이 기존 회원과 같으면 자동 연결하지 않고, 충돌 안내를 반환합니다.

## 7. 사용된 Java·Spring 핵심 개념

Java Stream, interface 다형성, Optional 체인, Spring DI/transaction, `String.isBlank`, OAuth 외부 토큰의 검증 경계를 사용합니다.

## 8. 코드에 충실한 예시

`GOOGLE`은 `google`로 정규화됩니다. 이미 연결된 Google `sub`가 있으면 해당 회원으로 로그인합니다. 새 `sub`의 이메일이 기존 계정과 같으면 자동 연결하지 않고 기존 로그인 방식을 안내합니다. 외부 Access Token은 DB에 저장하지 않으며, 서비스 Refresh Token은 별도 세션 서비스에서 해시로 관리합니다.

## 9. 요약

제공자별 검증, provider ID 기반 identity 조회, 이메일 충돌 차단, 서비스 토큰 세션 발급을 공통 흐름으로 연결합니다.
