# 서비스 카탈로그

## 저장 구조와 API

`services` 테이블은 서비스 이름, 카테고리, 설명, 가격, 이미지 키를 영속화합니다. `V10__create_service_catalog.sql`은 테이블과 인덱스를 만들고 기존 서비스 카탈로그를 초기 데이터로 입력합니다.

공개 화면은 `GET /api/services`와 선택적 `category` 값으로 목록을 조회합니다. 관리자는 서버에서 ADMIN 권한을 확인한 뒤 `POST /admin/services`, `PUT /admin/services/{id}`, `DELETE /admin/services/{id}`로 상품을 변경합니다.

## 검증과 변경

요청 DTO가 이름·카테고리·설명·가격·이미지 키를 검증하고, DB의 가격 CHECK 제약도 음수 가격을 거부합니다. 조회와 변경은 같은 저장소를 사용하므로 공개 화면에 관리자 변경이 반영됩니다.
