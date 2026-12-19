# Flyway Migration 규칙

## 절대 규칙

1. `src/main/resources/db/migration`의 **기존 migration 파일은 수정, 이름 변경, 삭제하지 않습니다.** 이미 DB에 적용됐을 수 있고, 내용이 바뀌면 체크섬 불일치(`Migration checksum mismatch`)로 배포가 실패합니다.
2. 스키마를 바꿀 때는 **항상 새 버전 파일을 추가**합니다. 번호는 현재 가장 큰 버전 다음 번호를 씁니다. (예: 마지막이 V16이면 `V17__설명.sql`)
3. 이미 적용된 migration의 오류를 고치고 싶을 때도 기존 파일을 고치지 않고, 보정용 새 migration을 만듭니다.
4. 버전 번호는 중복되거나 건너뛰지 않게 합니다. 브랜치 병합 시 번호가 겹치면 나중에 병합하는 쪽이 번호를 올립니다.

## 설정

- `spring.flyway.baseline-on-migrate`는 `false`로 유지합니다.
- JPA `ddl-auto`는 `validate`를 유지합니다. 스키마 변경은 Flyway로만 합니다.
- DB 접속 정보는 환경변수 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`로만 받고, 코드나 문서에 값을 직접 쓰지 않습니다.

## DB 상태별 처리

- **빈 DB:** 앱 시작 시 모든 migration이 순서대로 적용됩니다. baseline은 실행하지 않습니다.
- **Flyway 이력(`flyway_schema_history`)이 있는 DB:** baseline을 실행하지 않습니다. 이력과 실제 스키마가 다르면 원인을 먼저 찾습니다.
- **Flyway 이력이 없는 기존 DB:** 임의로 baseline하지 말고 반드시 사용자에게 먼저 확인합니다. 실제 스키마가 어느 버전 결과와 정확히 일치하는지 검증된 경우에만 사용자 승인 후 baseline합니다.

## 체크섬 불일치가 발생했을 때

AI가 임의로 `flyway repair`, `flyway_schema_history` 직접 수정, 스키마 삭제를 하지 않습니다. 아래 순서로 사용자에게 안내만 합니다.

1. `git log -- src/main/resources/db/migration/V<번호>__*.sql`로 해당 파일이 수정된 이력을 확인합니다.
2. 수정된 내용이 DB에 반영됐는지 확인합니다.
3. 가능하면 파일을 원래 내용으로 되돌리고, 바꾸려던 내용은 새 버전 파일로 옮깁니다.
4. 되돌릴 수 없을 때만, 사용자가 백업을 만든 뒤 repair나 체크섬 갱신을 직접 실행하도록 안내합니다.

## 작업 전 체크리스트

- migration 폴더에서 변경된 파일이 **새로 추가된 파일뿐**인지 확인합니다. (`git diff --name-status`에서 `A`만 허용, `M`/`D`/`R`은 경고)
- 새 migration의 버전 번호가 기존 최대 번호보다 큰지 확인합니다.