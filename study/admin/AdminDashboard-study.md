# 관리자 대시보드 집계

## 요청 흐름

`GET /admin/dashboard?period=WEEK|MONTH|QUARTER|YEAR` 요청은 `SecurityConfig`의 `/admin/**` 규칙으로 ADMIN 권한을 검사한 뒤 `AdminDashboardController`에 도달합니다. 누적 건수와 전체 예약 상태 응답은 유지하고, 선택 기간의 생성 시각 집계는 `periodStatistics`에 추가합니다. 기간을 생략한 기존 요청은 MONTH를 사용합니다.

## 상태별 집계

예약 enum 전체를 먼저 0건으로 준비하고 DB 그룹 집계 결과를 반영합니다. 아직 예약이 없는 상태도 응답에서 빠지지 않아 프런트가 별도 가짜 데이터 없이 상태별 현황을 표시할 수 있습니다.

기간은 Asia/Seoul의 오늘을 기준으로 시작 시각을 포함하고 다음 날 00:00을 제외합니다. 1주는 오늘 포함 7일, 1개월은 한 달 전 날짜부터, 1분기는 3개월 전 날짜부터 일별·주별 축을 만들고, 1년은 이번 달을 포함한 12개 달을 월별로 표시합니다. PostgreSQL `date_trunc`로 회원·게시글·예약 생성 시각을 DB에서 그룹화하고 서버가 비어 있는 축을 0건으로 채웁니다. 예약 상태 집계도 예약의 `createdAt`으로 같은 기간을 제한합니다.

회원 테이블에는 과거 가입 시각이 없어 `V11__add_member_created_at.sql`은 nullable 컬럼만 추가합니다. 기존 가입일을 현재 시각으로 채워 통계를 왜곡하지 않으며, 통계 응답의 `membersWithoutCreatedAt`으로 기간 계산에서 제외되는 레거시 수를 알립니다. 신규 회원 생성부터 Asia/Seoul 감사 시각을 기록합니다. 서비스는 생성 이력이 없으므로 누적 서비스 수만 제공합니다.

## 집계 스냅샷

`getDashboard`는 여러 repository 집계 쿼리를 한 트랜잭션에서 실행합니다. `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`를 사용해 호출 중 동시에 데이터가 바뀌어도 한 대시보드 응답은 같은 읽기 스냅샷을 기준으로 계산합니다. 읽기 전용 설정은 그대로 유지됩니다.
