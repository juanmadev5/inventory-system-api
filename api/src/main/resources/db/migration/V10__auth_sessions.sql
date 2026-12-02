-- One row per logged-in session - see docs/specs/16-session-refresh/requirements.md.
-- Only the refresh token's SHA-256 hash is stored, never the token itself.
CREATE TABLE auth_sessions (
    id                 UUID PRIMARY KEY,
    user_id            UUID        NOT NULL REFERENCES users (id),
    refresh_token_hash VARCHAR(64) NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    expires_at         TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_auth_sessions_refresh_token_hash ON auth_sessions (refresh_token_hash);
CREATE INDEX ix_auth_sessions_user_id ON auth_sessions (user_id);
CREATE INDEX ix_auth_sessions_expires_at ON auth_sessions (expires_at);
