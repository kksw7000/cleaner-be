# Kakao OAuth2 Client 학습 가이드

> 원본: `KakaoOAuth2UserService.java`, `OAuth2LoginSuccessHandler.java`, `OAuth2LoginFailureHandler.java`, `SecurityConfig.java`

## 1. 역할과 실행 흐름

Spring Security OAuth2 Client가 Kakao 인가 코드 콜백의 `state` 확인, 토큰 교환, 사용자 정보 조회를 처리합니다. 사용자 정보 조회가 끝나면 전용 서비스가 Kakao의 중첩된 응답을 검증하고, 성공 핸들러가 기존 OAuth 회원 서비스에 전달해 내부 JWT와 Refresh Token을 발급합니다.

## 2. Kakao OAuth2 설정

`application.yaml`은 `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET`, `KAKAO_REDIRECT_URI`를 Kakao Client Registration에 연결합니다. provider의 인가·토큰·사용자 정보 URL은 Kakao 공식 endpoint이며 사용자 ID 속성은 `id`입니다. `profile_nickname`, `account_email` 동의항목이 필요합니다. Client ID가 설정되지 않은 개발 환경에서도 기존 테스트와 서버가 시작되도록 `kakao-not-configured`를 기본값으로 사용합니다. 실제 로그인을 하려면 유효한 REST API 키를 설정해야 합니다.

## 3. 사용자 정보 검증 및 변환

`KakaoOAuth2UserService`는 기본 `DefaultOAuth2UserService`에 사용자 정보 조회를 맡긴 뒤 최상위 `id`와 `kakao_account.email`, `kakao_account.profile.nickname`을 읽습니다. 이메일은 `is_email_valid`와 `is_email_verified`가 모두 `true`여야 하며, ID·이메일·닉네임이 누락되거나 공백이면 인증을 거부합니다. 통과한 값은 `{id, email, name}` 속성으로 정리해 후속 처리에서 공급자 고유 ID를 이용할 수 있게 합니다.

## 4. 회원 연결 및 토큰 발급

성공 핸들러는 정규화한 Kakao 사용자 정보를 `OAuthService.loginWithUserInfo`에 전달합니다. 기존 `oauth_identities`에 공급자 ID가 있으면 해당 회원으로 로그인합니다. 처음 보는 ID의 이메일이 이미 사용 중이면 기존 계정과 자동 연결하지 않고 오류 코드를 반환합니다. 새 이메일이면 회원과 OAuth identity를 저장하고 기존 Refresh Token 서비스에서 내부 토큰 쌍을 발급합니다. 정지 계정도 로그인할 수 없습니다.

## 5. 브라우저 리다이렉트

시작 URL은 `GET /oauth2/authorization/kakao`이고, 기본 백엔드 콜백은 `GET /login/oauth2/code/kakao`입니다. 성공 시 Refresh Token은 기존과 같은 HttpOnly 쿠키로 설정하고, Access Token과 공개 회원 정보는 설정된 `KAKAO_LOGIN_CALLBACK_URL`의 URL fragment로 보냅니다. Fragment는 HTTP 요청 및 Referer에 포함되지 않지만 브라우저 주소창에는 남을 수 있으므로 프런트엔드는 값을 읽어 저장한 직후 `history.replaceState`로 제거해야 합니다. 실패 시 토큰이나 내부 예외 메시지는 전달하지 않고 `error` 코드만 보냅니다.

## 6. 환경변수

- `KAKAO_CLIENT_ID`: Kakao Developers 앱의 REST API 키입니다.
- `KAKAO_CLIENT_SECRET`: Kakao Client Secret을 활성화한 앱에서만 설정합니다. 서버에만 보관합니다.
- `KAKAO_REDIRECT_URI`: Kakao Developers에 등록한 백엔드 콜백 URI입니다. 기본 로컬 값은 `http://localhost:8080/login/oauth2/code/kakao`입니다.
- `KAKAO_LOGIN_CALLBACK_URL`: 로그인 결과를 받을 프런트엔드 callback 주소입니다. 기본 로컬 값은 `http://localhost:3000/auth/kakao/callback`입니다.

운영에서 프런트엔드와 백엔드가 서로 다른 사이트라면 기존 Refresh Token 쿠키 설정도 확인해야 합니다. HTTPS에서는 `JWT_REFRESH_COOKIE_SECURE=true`로 설정하고, cross-site 쿠키가 필요하면 `JWT_REFRESH_COOKIE_SAME_SITE=None`으로 설정합니다.

## 7. 보안 설정

OAuth2 요청의 `state`를 콜백까지 보관하기 위해 보안 체인은 임시 세션 생성을 허용합니다. 성공·실패 핸들러는 OAuth 임시 세션을 폐기하며, 서비스 API 인증은 기존 JWT 필터를 계속 사용합니다. Redirect 대상은 요청값이 아니라 서버 환경변수로 고정합니다. Refresh Token은 본문이나 URL로 전달하지 않습니다.

## 8. 프런트엔드 연결 계약

로그인 버튼은 브라우저를 백엔드 `/oauth2/authorization/kakao`로 이동시킵니다. 프런트엔드 callback route는 fragment를 읽고 성공 토큰 정보를 기존 auth store에 저장하거나 `error` 코드를 사용자 메시지로 변환해야 합니다. 브라우저가 백엔드 Refresh Token 쿠키를 보내도록 API 요청에 credentials를 포함하고, 운영 CORS origin 및 SameSite 설정을 실제 도메인에 맞춰야 합니다.

## 9. 요약

Spring Security OAuth2 Client가 외부 OAuth 프로토콜 처리를 맡고, 기존 OAuth 회원·JWT 세션 로직은 재사용합니다. Kakao 이메일 검증 및 기존 계정 충돌 정책은 유지하며, 프런트 콜백 URL과 동의항목 설정이 완료되어야 브라우저 로그인까지 연결됩니다.
