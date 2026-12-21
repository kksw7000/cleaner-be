-- 기존 세션에는 원문 refresh token이 없어 해시를 계산할 수 없으므로 안전하게 모두 만료합니다.
DELETE FROM refresh_token_sessions;

ALTER TABLE refresh_token_sessions
	DROP COLUMN current_token_id,
	ADD COLUMN current_token_hash varchar(64) NOT NULL;

ALTER TABLE refresh_token_sessions
	ADD CONSTRAINT uk_refresh_token_sessions_current_token_hash UNIQUE (current_token_hash);
