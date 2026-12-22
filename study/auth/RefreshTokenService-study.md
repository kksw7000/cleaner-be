# RefreshTokenService 학습 가이드

> 원본: [RefreshTokenService.java](../../src/main/java/com/cleaner/be/auth/RefreshTokenService.java), [RefreshTokenSession.java](../../src/main/java/com/cleaner/be/auth/RefreshTokenSession.java)

## 1. 역할과 실행 시점

로그인 때 Refresh Token 세션을 만들고, 갱신 때 현재 토큰을 한 번만 사용하도록 회전하며, 로그아웃·재사용 감지 시 세션을 폐기합니다. 원문 토큰은 DB에 저장하지 않습니다.

## 2. 해시 저장

발급한 Refresh Token 원문을 UTF-8로 인코딩해 SHA-256으로 해시하고, 64자리 16진수 문자열만 `refresh_token_sessions.current_token_hash`에 저장합니다. Refresh Token은 충분한 엔트로피를 가진 서명 토큰이므로 빠른 단방향 해시를 사용하며, 입력 토큰과 저장된 해시는 `MessageDigest.isEqual`로 비교합니다.

## 3. 회전과 재사용 감지

`rotate`는 서명과 만료를 검증한 뒤 세션 행을 잠그고 회원 ID·세션 상태·현재 토큰 해시를 확인합니다. 정상 토큰이면 새 토큰을 발급하고 세션의 해시와 만료 시각을 바꿉니다. 이전 토큰이 다시 제출되거나 세션의 현재 해시와 일치하지 않으면 해당 세션 계열을 폐기합니다.

`revoke`는 로그아웃 때 세션을 폐기합니다. Access Token도 같은 세션 계열을 참조하므로 폐기 이후 보호 API 요청이 거부됩니다.

## 4. 마이그레이션 영향

기존 DB에는 Refresh Token 원문이 없으므로 기존 UUID 식별자를 새 토큰 해시로 변환할 수 없습니다. 새 마이그레이션은 기존 세션을 비운 뒤 해시 컬럼을 추가하므로 배포 후 사용자는 다시 로그인해야 합니다.

## 5. 검증 범위

`RefreshTokenServiceTest`는 로그아웃 폐기, 이전 토큰 재사용 감지, 만료 세션 정리, DB에 원문 대신 해시를 저장하는 동작과 회전 시 해시 교체를 확인합니다.
