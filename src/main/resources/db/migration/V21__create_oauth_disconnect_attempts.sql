CREATE TABLE oauth_disconnect_attempts (
    member_id BIGINT PRIMARY KEY REFERENCES members(id) ON DELETE CASCADE,
    provider_user_id VARCHAR(100) NOT NULL,
    access_token_hash VARCHAR(64) NOT NULL,
    provider_revoked BOOLEAN NOT NULL DEFAULT FALSE
);
