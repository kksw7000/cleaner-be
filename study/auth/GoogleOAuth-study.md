# Google OAuth 연동 학습 가이드

> 원본: `GoogleOAuthConfigController.java`, `GoogleOAuthTokenVerifier.java`, `GoogleOAuthConfigResponse.java`

## 1. 역할과 실행 흐름

로그인 화면이 Google Identity Services를 준비할 때 설정된 공개 Client ID를 받고, 사용자가 Google 인증을 마치면 프런트엔드가 받은 Access Token을 백엔드 OAuth API에 전달합니다. 백엔드는 Google tokeninfo에서 발급 대상 Client ID를 확인한 뒤 userinfo에서 계정과 인증 이메일을 확인하고 공통 OAuth 로그인 흐름에 넘깁니다.

## 2. Client ID 설정 API

`GoogleOAuthConfigController`는 `google.client-id` 설정을 읽고 `GET /api/auth/oauth/google/client-id`에서 Client ID만 반환합니다. 설정이 비어 있으면 `503 Service Unavailable`로 알립니다. Client ID는 브라우저 OAuth 초기화에 사용되는 공개 식별자이며 `GOOGLE_CLIENT_SECRET`은 이 응답에 포함하지 않습니다.

백엔드 `application.yaml`은 `GOOGLE_CLIENT_ID` 환경변수를 `google.client-id`로 연결합니다. Google Cloud Console에는 로컬 개발 및 배포 사이트의 JavaScript 출처를 등록해야 합니다.

## 3. 프런트엔드 인증 흐름

로그인 페이지는 설정 API와 Google Identity Services 스크립트를 미리 준비합니다. Google 버튼은 준비가 끝난 후 활성화되며, 사용자 클릭 안에서 Google 팝업을 요청해 브라우저의 사용자 동작 권한이 유지되도록 합니다. 요청 scope는 `openid email profile`입니다.

Google이 Access Token을 돌려주면 프런트엔드는 `POST /api/auth/oauth/google`에 `{ "accessToken": "..." }`을 보내고, 응답의 내부 Access Token과 회원 정보를 auth store에 저장합니다. Refresh Token은 기존 로그인과 동일하게 HttpOnly 쿠키로 처리됩니다. 이메일이 기존 회원과 충돌하면 자동 연결하지 않고 `409 OAUTH_EMAIL_EXISTS` 안내를 표시합니다.

## 4. Google Access Token 검증

`GoogleOAuthTokenVerifier`는 `OAuthTokenVerifier` 구현체이며 `google` provider만 지원합니다. 빈 토큰이나 Client ID 설정 누락은 외부 요청 전에 거부합니다. 먼저 `https://oauth2.googleapis.com/tokeninfo`에 토큰을 전달하고, `audience`, `issued_to`, `aud`, `azp` 중 하나가 서버의 `GOOGLE_CLIENT_ID`와 일치하는지 확인합니다. 이어서 토큰을 `https://openidconnect.googleapis.com/v1/userinfo`에 Authorization Bearer 헤더로 전달해 `sub`, 이메일, 이름을 확인합니다. Google이 토큰을 거부하거나 이메일을 verified로 표시하지 않으면 로그인을 거부합니다. 외부 Access Token은 DB나 로그에 저장하지 않습니다.

유효한 응답의 `sub`, `email`, `name`은 `OAuthUserInfo`로 변환되고 `OAuthService`가 회원을 조회·생성한 뒤 서비스 자체 JWT를 발급합니다. 외부 Access Token은 URL이나 로그에 넣지 않습니다.

## 5. Client Secret 주의사항과 제한

브라우저 Access Token 흐름은 공개 Client ID만 사용하므로 Client Secret을 프런트엔드에 넣지 않습니다. Client Secret은 서버 환경에만 보관합니다. 이 구현에서 실제 연결되는 제공자는 Google이며, 네이버와 카카오 버튼은 해당 제공자 verifier가 추가되기 전까지 기존 미연동 안내를 표시합니다.

## 6. 검증 범위

`GoogleOAuthTokenVerifierTest`는 Client ID audience 일치·불일치, 정상 userinfo 응답, 이메일 미인증, Google의 401 응답, 빈 토큰 및 Client ID 설정 누락을 외부 네트워크 없이 확인합니다. `GoogleOAuthConfigControllerTest`는 설정된 Client ID만 노출하고 누락 설정을 503으로 처리하는지 확인합니다.
