-- Additive-only table for user match following (safe for existing Neon data).

CREATE TABLE IF NOT EXISTS followed_matches (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    match_id    VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, match_id)
);

CREATE INDEX IF NOT EXISTS idx_followed_matches_user ON followed_matches (user_id, created_at DESC);
