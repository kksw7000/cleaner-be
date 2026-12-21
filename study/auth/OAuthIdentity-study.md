# OAuthIdentity 학습 가이드

> 원본: [OAuthIdentity.java](../../src/main/java/com/cleaner/be/auth/OAuthIdentity.java), [OAuthIdentityRepository.java](../../src/main/java/com/cleaner/be/auth/OAuthIdentityRepository.java)

## 1. 역할과 사용 시점

`OAuthIdentity`는 내부 회원과 외부 OAuth 계정의 연결을 별도 테이블에 저장합니다. 로그인 식별자는 제공자와 제공자 고유 ID의 조합이며, 이메일은 계정 연결 키로 사용하지 않습니다.

## 2. 데이터베이스 제약

`uk_oauth_identities_provider_subject`는 같은 Google `sub` 등 제공자 ID가 두 회원에 연결되는 것을 막습니다. `uk_oauth_identities_member_provider`는 한 회원에게 같은 제공자 유형을 중복 연결하지 못하게 합니다. `member_id` 외래 키는 회원 삭제 시 identity도 함께 삭제합니다.

기존 `members.oauth_provider` 및 `oauth_provider_user_id` 값은 새 테이블로 옮기는 Flyway 마이그레이션에서 보존합니다. 기존 회원 컬럼은 관리자 화면의 가입 유형 표시와 이전 데이터 호환에 남아 있습니다.

## 3. 로그인 흐름

`OAuthService`는 제공자 토큰을 검증한 다음 `OAuthIdentityRepository.findByProviderAndProviderUserId`를 호출합니다. 연결된 identity가 있으면 해당 회원으로 로그인합니다. 처음 보는 제공자 ID의 이메일이 이미 사용 중이면 계정을 자동 연결하지 않고 충돌 응답을 반환합니다. 새 이메일인 경우에만 회원과 identity를 함께 생성합니다.

## 4. 검증 범위

`OAuthServiceTest`는 기존 이메일 계정에 자동 연결하지 않는지, 신규 identity를 저장하는지, 재로그인 때 제공자 ID로 기존 회원을 찾는지 확인합니다. 데이터베이스 UNIQUE 제약은 동시 요청에서도 중복 연결을 차단합니다.
