# 네이버 OAuth 로그인

네이버 소셜로그인은 프런트엔드가 네이버 Authorization Code를 받고 백엔드가 이를 서버 측에서 교환하는 흐름을 사용합니다.

1. 로그인 화면은 `GET /api/auth/oauth/naver/config`로 공개 Client ID와 콜백 URI를 조회합니다.
2. 프런트엔드는 브라우저에 난수 `state`를 보관한 뒤 네이버 authorize 주소로 이동합니다.
3. 네이버는 설정된 콜백 주소로 Authorization Code와 `state`를 돌려줍니다.
4. 콜백 화면은 저장한 `state`와 네이버가 돌려준 `state`가 일치하는지 확인합니다.
5. 프런트엔드는 `POST /api/auth/oauth/naver/callback`에 `code`와 `state`를 전달합니다.
6. `NaverOAuthTokenVerifier`는 네이버 토큰 엔드포인트에서 Authorization Code를 Access Token으로 교환합니다.
7. 같은 컴포넌트가 Bearer Access Token으로 네이버 프로필을 조회해 `id`, 이메일, 이름을 받습니다.
8. `OAuthService`는 기존 소셜 로그인 규칙에 따라 회원을 조회하거나 생성하고 내부 JWT를 발급합니다.

`NAVER_CLIENT_SECRET`은 서버에서만 사용하며 공개 설정 응답과 프런트엔드 코드에 포함하지 않습니다. 네이버 고유 사용자 ID는 `provider_user_id`로 저장하고 이메일은 중복 가입을 확인하는 용도로만 사용합니다. 네이버 설정이 없거나 네이버 API 요청이 실패하면 기존 소셜 로그인 예외에 따라 서비스 사용 불가 또는 인증 실패로 처리합니다.

네이버 개발자 센터에는 로그인 callback으로 `https://cleaner-be.onrender.com/api/auth/naver/callback`을 등록하고, 연결 해제 callback으로 `https://cleaner-be.onrender.com/api/auth/naver/disconnect`를 등록합니다. 로그인 callback은 네이버의 `code`와 `state`를 확인한 뒤 서버에서 토큰과 회원 세션을 처리하고 프런트엔드로 돌아갑니다. 연결 해제 요청은 인증된 네이버 회원의 HttpOnly Access Token 쿠키를 읽어 네이버 토큰 철회 API를 호출한 뒤 내부 회원을 삭제합니다.

로그인 요청에는 `locale=ko_KR`을 전달해 네이버 인증 화면에 한국어 표시를 요청합니다. 다만 네이버 공식 OAuth 명세의 인증 요청 변수에는 `locale`이 포함되지 않으므로, 실제 언어는 네이버가 브라우저 설정과 서비스 정책을 기준으로 결정할 수 있습니다.
