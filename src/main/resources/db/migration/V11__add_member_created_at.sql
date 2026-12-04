-- 신규 가입 시각을 기록하지만 기존 회원의 과거 가입일은 복원할 근거가 없어 NULL로 보존합니다.
ALTER TABLE members ADD COLUMN created_at timestamp(6);

CREATE INDEX idx_members_created_at ON members (created_at);
