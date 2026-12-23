# 네이버 OAuth 로그인

네이버 소셜로그인의 기본 경로는 서버가 state를 발급하고 백엔드가 Authorization Code를 교환하는 callback 흐름입니다.

1. 로그인 화면은 `GET /api/auth/oauth/naver/config`를 호출합니다. 백엔드는 공개 Client ID, callback URI, 예측 불가능한 `state`를 응답하고 같은 state를 HttpOnly 쿠키(`/api/auth`)에 저장합니다.
2. 프런트엔드는 설정 API 응답의 `state`를 포함해 네이버 authorize 주소로 이동합니다. 별도의 프런트엔드 state 값은 만들지 않습니다.
3. 네이버는 등록된 백엔드 callback `GET /api/auth/naver/callback`에 `code`와 `state`를 전달합니다.
4. 백엔드는 callback의 state와 HttpOnly 쿠키 값을 비교합니다. 일치하면 `NaverOAuthTokenVerifier`가 네이버 토큰 엔드포인트에서 코드를 교환하고 Bearer 토큰으로 프로필을 조회합니다.
5. `OAuthService`가 기존 소셜 로그인 규칙에 따라 회원을 조회하거나 생성하고 내부 Refresh Token을 발급합니다. 백엔드는 Refresh Token과 연결 해제용 네이버 Access Token을 HttpOnly 쿠키로 설정하고 프런트엔드의 `/auth/naver/callback?naver=success`로 리디렉션합니다.
6. 프런트엔드 callback은 `/api/auth/refresh`를 호출해 내부 Access Token을 복구한 뒤 프로필 세션을 선택적으로 보강합니다.

`NAVER_CLIENT_SECRET`은 서버에서만 사용하며 공개 설정 응답과 프런트엔드 코드에 포함하지 않습니다. 네이버 고유 사용자 ID는 `provider_user_id`로 저장하고 이메일은 중복 가입을 확인하는 용도로만 사용합니다. 네이버 설정이 없거나 네이버 API 요청이 실패하면 기존 소셜 로그인 예외에 따라 서비스 사용 불가 또는 인증 실패로 처리합니다.

POST `/api/auth/oauth/naver/callback` 호환 경로도 서버 발급 state 쿠키를 검증하며, 성공하면 기본 경로와 동일하게 네이버 연결 해제용 쿠키를 설정합니다. 두 callback 모두 동일한 state 및 쿠키 검증을 적용합니다.

네이버 개발자 센터에는 로그인 callback으로 `https://cleaner-be.onrender.com/api/auth/naver/callback`을 등록하고, 연결 해제 callback으로 `https://cleaner-be.onrender.com/api/auth/naver/disconnect`를 등록합니다. 프런트엔드 callback은 기존 계정 토큰을 먼저 비운 뒤 새 Refresh Token으로 Access Token을 복구해 계정 간 프로필 혼합을 방지합니다.

연결 해제는 먼저 내부 회원의 `oauthProviderUserId`와 네이버 Access Token의 프로필 ID가 일치하는지 확인합니다. 그 후 `oauth_disconnect_attempts`에 회원 ID, 제공자 ID, 토큰 해시와 폐기 완료 상태를 기록해 네이버 폐기와 내부 회원 삭제를 별도 단계로 처리합니다. 삭제 직전에는 행 잠금으로 같은 시도의 토큰 해시와 폐기 완료 상태를 다시 확인하고, 그 검증과 회원 삭제를 한 DB 트랜잭션으로 묶어 동시 재시도와 경합하지 않게 합니다. 외부 폐기가 성공한 뒤 DB 삭제가 실패하면 저장된 폐기 상태를 확인해 네이버 호출이나 이전 토큰 쿠키 없이 내부 삭제만 재시도할 수 있습니다. 폐기 완료 전 재시도는 기존 토큰 해시가 일치하면 이어서 처리하고, 새 토큰이면 같은 네이버 사용자 ID를 검증한 뒤 해시를 교체하고 폐기를 재개합니다. 원문 토큰은 DB에 저장하지 않습니다.

로그인 요청에는 `locale=ko_KR`을 전달해 네이버 인증 화면에 한국어 표시를 요청합니다. 다만 네이버 공식 OAuth 명세의 인증 요청 변수에는 `locale`이 포함되지 않으므로, 실제 언어는 네이버가 브라우저 설정과 서비스 정책을 기준으로 결정할 수 있습니다.
