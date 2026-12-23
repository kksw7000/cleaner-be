# 백엔드 실행 안내

## 사전 준비

- Java 17
- PostgreSQL 데이터베이스
- Google 또는 Kakao OAuth 클라이언트 정보 (사용하는 소셜 로그인에 따라 필요)

백엔드 폴더(`be`)에서 `.env` 파일을 만들고 아래 항목을 환경에 맞게 설정합니다. `.env`는 Git에서 제외되므로 실제 비밀번호나 키를 저장해도 저장소에 포함되지 않습니다.

```properties
DB_URL=jdbc:postgresql://localhost:5432/데이터베이스명
DB_USERNAME=PostgreSQL_사용자명
DB_PASSWORD=PostgreSQL_비밀번호
DB_SSL_MODE=disable
JWT_SECRET=Base64로_인코딩한_32바이트_이상의_비밀키
JWT_REFRESH_COOKIE_SECURE=false
JWT_REFRESH_COOKIE_SAME_SITE=Lax
CORS_ALLOWED_ORIGINS=http://localhost:3000
FLYWAY_ENABLED=true
# Google OAuth 설정
# GOOGLE_CLIENT_ID=Google_OAuth_클라이언트_ID
# GOOGLE_CLIENT_SECRET=Google_OAuth_클라이언트_시크릿
# Kakao OAuth 설정
# KAKAO_CLIENT_ID=카카오_앱_REST_API_키
# KAKAO_CLIENT_SECRET=카카오_Client_Secret_활성화_시_시크릿
# KAKAO_REDIRECT_URI=http://localhost:8080/login/oauth2/code/kakao
# KAKAO_LOGIN_CALLBACK_URL=http://localhost:3000/auth/kakao/callback
```

`JWT_SECRET`은 Base64 형식이어야 하며 디코딩한 값이 최소 32바이트여야 합니다. 로컬 HTTP 환경에서는 refresh 쿠키의 `JWT_REFRESH_COOKIE_SECURE`를 `false`로 설정하고, HTTPS 환경에서는 `true`로 설정합니다. Google 로그인을 사용하려면 Google Cloud Console에서 OAuth 클라이언트를 만들고 `GOOGLE_CLIENT_ID`를 설정합니다. Client Secret은 서버 환경에만 보관하며 프런트엔드에 전달하지 않습니다.

Kakao 로그인을 사용하려면 Kakao Developers에서 앱을 만들고 `KAKAO_CLIENT_ID`에 앱의 REST API 키를 설정합니다. 동의항목에서 `profile_nickname`, `account_email`을 사용할 수 있도록 설정해야 하며, 이메일은 유효·인증된 값만 로그인에 사용합니다. `KAKAO_REDIRECT_URI`는 Kakao Developers의 Redirect URI에 등록한 백엔드 콜백과 완전히 일치해야 합니다. Client Secret 기능을 켠 경우에만 `KAKAO_CLIENT_SECRET`을 설정합니다. `KAKAO_LOGIN_CALLBACK_URL`은 로그인 결과를 받을 프런트엔드 경로이며, 프런트엔드는 URL fragment의 `accessToken`, `tokenType`, `accessTokenExpiresIn`, `email`, `name`, `role` 또는 `error` 값을 처리해야 합니다. Access Token을 auth store에 저장한 직후 `history.replaceState`로 fragment를 지우고, Refresh Token은 백엔드가 발급하는 HttpOnly 쿠키로 유지합니다.

운영 Neon 연결은 `DB_URL`과 `FLYWAY_DB_URL` 모두에 `sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`를 지정합니다. 애플리케이션 데이터소스에는 `DefaultJavaSSLFactory`가 설정되어 있지만 Flyway는 별도 JDBC URL로 연결하므로, Flyway URL에도 `sslfactory`를 명시해야 합니다. 예: `jdbc:postgresql://<host>:5432/<database>?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`. 이 SSL factory는 JVM trust store를 사용하므로, 실행 JVM이 서버 인증서의 인증 기관을 신뢰해야 합니다. JDBC 드라이버는 URL에 `sslmode`가 명시되면 `DB_SSL_MODE` 속성보다 URL 값을 우선하므로, 기존 `sslmode=require`는 반드시 `verify-full`로 바꿔야 합니다. `require`는 TLS 연결만 요구하고 서버 인증서와 호스트명은 검증하지 않습니다. 로컬 Docker PostgreSQL은 TLS를 설정하지 않으므로 Compose에서만 `DB_SSL_MODE=disable`을 사용합니다.

운영에서는 런타임 앱 계정과 Flyway 마이그레이션 계정을 분리합니다. Flyway는 기본 비활성화이며 런타임 배포에는 `DB_USERNAME`/`DB_PASSWORD`로 DML 권한만 가진 앱 계정을 지정합니다. 별도 배포 마이그레이션 작업에는 앱 데이터소스용 `DB_*` 설정과 함께 `FLYWAY_ENABLED=true`, `FLYWAY_DB_URL`, `FLYWAY_DB_USERNAME`, `FLYWAY_DB_PASSWORD`를 지정합니다. Neon 소유자 계정은 마이그레이션 작업에만 사용하고, 앱 계정에는 필요한 테이블의 DML 및 시퀀스 권한만 부여합니다. 로컬 Docker Compose는 Flyway를 활성화하며 단일 로컬 계정을 사용할 수 있습니다.

운영 배포는 CI 테스트·빌드 통과 후, 런타임 앱을 시작하기 전에 별도 마이그레이션 작업이 성공하도록 구성합니다. 마이그레이션 작업이 `FLYWAY_DB_URL`로 적용하는 DB와 스키마가 런타임의 `DB_URL` 대상과 같은지 확인하고, `flyway_schema_history`에 새 버전이 기록되며 필수 테이블과 컬럼이 존재할 때만 새 앱 버전을 기동합니다. 마이그레이션이 실패하거나 대상이 다르면 배포를 중단합니다. 런타임 앱에서는 `FLYWAY_ENABLED=false`를 유지하고, 스키마 검증 설정을 `update`나 `create`로 바꾸지 않습니다.

`CORS_ALLOWED_ORIGINS`에는 프론트엔드 origin을 쉼표로 구분해 입력합니다. 배포 환경에서는 실제 프론트엔드 주소로 바꾸며, credentials를 사용하는 요청을 위해 와일드카드(`*`) 대신 정확한 origin을 지정합니다. CORS 허용 헤더에는 JWT `Authorization`과 비로그인 방문자 중복 조회 방지용 `X-Visitor-Id`가 포함됩니다.

## 백엔드 실행

터미널에서 백엔드 폴더로 이동한 뒤 Gradle Wrapper로 Spring Boot를 실행합니다.

```
powershell

.\gradlew.bat bootRun
```

macOS 또는 Linux에서는 다음 명령을 사용합니다.

```
bash

./gradlew bootRun
```

Gradle Wrapper가 필요한 Gradle 버전을 자동으로 준비하므로 별도로 Gradle을 설치할 필요는 없습니다. 서버를 종료하려면 실행 중인 터미널에서 `Ctrl+C`를 누릅니다.

## 빌드 및 JAR 실행

Windows에서는 다음 명령으로 테스트를 포함해 빌드하고 JAR 파일을 실행할 수 있습니다.

```
powershell

.\gradlew.bat clean build
java -jar .\build\libs\be-0.0.1-SNAPSHOT.jar
```

macOS 또는 Linux에서는 다음과 같이 실행합니다.

```
bash

./gradlew clean build
java -jar build/libs/be-0.0.1-SNAPSHOT.jar
```

## Docker로 로컬 실행

Docker Desktop을 실행하고 백엔드 폴더에서 다음 명령을 실행하면 PostgreSQL과 백엔드 컨테이너를 함께 시작합니다.

```powershell
docker compose up --build
```

`.env`에 기존 DB 계정 정보와 백엔드 필수 환경 변수를 설정해야 합니다. 로컬 PostgreSQL 데이터베이스 이름은 기본 `cleaner`이며, 바꾸려면 `.env`에 `POSTGRES_DB`를 설정합니다. Compose가 컨테이너 간 DB 주소를 `db`로 지정하므로 기존 `DB_URL` 값은 컨테이너 실행 시 자동으로 대체됩니다.

종료할 때는 다음 명령을 사용합니다. 데이터베이스 볼륨은 유지되며, `docker compose down -v`를 실행하면 로컬 DB 데이터도 삭제됩니다.

```powershell
docker compose down
```

이미지 빌드에서는 `.env`를 제외하므로 비밀 값이 컨테이너 이미지에 포함되지 않습니다. Render 배포에서는 Root Directory를 `cleaner-be`, Runtime을 `Docker`로 선택하고, `.env`의 필요한 값을 Render 환경 변수에 따로 등록합니다. 운영 DB는 Compose의 로컬 PostgreSQL 대신 관리형 PostgreSQL을 연결하고, 런타임 앱 계정과 Flyway 계정은 배포 작업별로 분리하세요.

### V19 배포 순서

V19는 `current_token_id`를 삭제하고 기본값이 없는 `current_token_hash`를 추가하므로, 이전 ORM을 사용하는 구버전 인스턴스는 마이그레이션 이후 세션 조회·저장에서 실패합니다. 배포 시 **구버전 인스턴스 전체 종료 → V19 적용 → 신버전 기동** 순서를 지키세요. 먼저 모든 구버전 인스턴스와 요청 처리 프로세스를 종료한 뒤, 별도 Flyway 작업으로 V19 적용이 성공한 것을 확인하고, 그 다음 신버전을 기동합니다. 마이그레이션이 끝난 뒤에도 구버전이 요청을 처리하도록 두어서는 안 됩니다. 무중단 배포가 필요하다면 구버전과 신버전 모두 조회·저장할 수 있는 스키마로 전환하는 호환 절차를 별도로 설계해야 합니다.

## Refresh Token 보안

로그인과 OAuth 로그인은 Refresh Token의 SHA-256 해시만 데이터베이스에 저장합니다. 갱신 요청은 현재 해시와 일치하는 토큰만 한 번 사용할 수 있으며, 이전 토큰 재사용이 감지되면 해당 로그인 세션을 폐기합니다. Access Token도 같은 세션에 연결되어 로그아웃이나 재사용 감지 후 서버에서 거부됩니다. 새 Flyway 마이그레이션은 기존 세션의 토큰 해시를 복구할 수 없으므로 기존 Refresh Token 세션을 모두 비웁니다. 배포 후 기존 로그인 사용자는 다시 로그인해야 합니다.

소셜 계정은 `oauth_identities` 테이블에서 제공자와 제공자 사용자 ID의 조합으로 식별합니다. 이메일이 기존 회원과 일치하면 자동 연결하지 않고 로그인을 거부하므로, 기존 가입 방식으로 로그인해야 합니다.

쿠키 인증을 사용하는 갱신·로그아웃 요청에는 설정된 `CORS_ALLOWED_ORIGINS`와 일치하는 `Origin` 헤더가 필요합니다. 이 기능 배포 후에는 서버 세션 기록이 없는 기존 토큰을 더 이상 사용할 수 없으므로, 기존 로그인 사용자는 다시 로그인해야 합니다.
