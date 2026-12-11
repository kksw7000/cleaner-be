CREATE TABLE refresh_token_sessions (
	family_id uuid PRIMARY KEY,
	member_id bigint NOT NULL REFERENCES members(id) ON DELETE CASCADE,
	current_token_id uuid NOT NULL,
	expires_at timestamp with time zone NOT NULL,
	revoked_at timestamp with time zone
);

CREATE INDEX idx_refresh_token_sessions_expires_at ON refresh_token_sessions (expires_at);
