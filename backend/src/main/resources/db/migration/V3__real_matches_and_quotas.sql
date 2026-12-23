-- V3: Unify real-world matches into persistent schema, add persistent quota tracking,
-- shared scorecard cache, real match score-update snapshots, and extra indexes.

-- Allow penalty runs in balls table
ALTER TABLE balls DROP CONSTRAINT IF EXISTS balls_extra_type_check;
ALTER TABLE balls ADD CONSTRAINT balls_extra_type_check
    CHECK (extra_type IN ('wide', 'no_ball', 'bye', 'leg_bye', 'penalty', 'none'));

-- Distinguish real provider matches from demo/simulated matches on the matches table
ALTER TABLE matches
    ADD COLUMN IF NOT EXISTS source VARCHAR(16) NOT NULL DEFAULT 'DEMO',
    ADD COLUMN IF NOT EXISTS external_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS tournament VARCHAR(255),
    ADD COLUMN IF NOT EXISTS match_type VARCHAR(16),
    ADD COLUMN IF NOT EXISTS state VARCHAR(16) NOT NULL DEFAULT 'LIVE',
    ADD COLUMN IF NOT EXISTS date_time_gmt TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS date_ist DATE,
    ADD COLUMN IF NOT EXISTS start_time_ist VARCHAR(64),
    ADD COLUMN IF NOT EXISTS bbb_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS raw_status TEXT,
    ADD COLUMN IF NOT EXISTS last_synced_at TIMESTAMPTZ;

ALTER TABLE matches DROP CONSTRAINT IF EXISTS chk_matches_source;
ALTER TABLE matches ADD CONSTRAINT chk_matches_source CHECK (source IN ('DEMO', 'REAL'));

ALTER TABLE matches DROP CONSTRAINT IF EXISTS chk_matches_state;
ALTER TABLE matches ADD CONSTRAINT chk_matches_state CHECK (state IN ('LIVE', 'UPCOMING', 'RESULT', 'ABANDONED'));

CREATE UNIQUE INDEX IF NOT EXISTS uq_matches_source_external_id
    ON matches (source, external_id)
    WHERE external_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_matches_source_date_ist ON matches (source, date_ist DESC);
CREATE INDEX IF NOT EXISTS idx_matches_source_state ON matches (source, state);

-- Persisted, monotonic real-match score snapshots (never masquerading as fabricated balls)
CREATE TABLE IF NOT EXISTS real_match_snapshots (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    seq             BIGINT NOT NULL,
    content_hash    VARCHAR(64) NOT NULL,
    state           VARCHAR(16) NOT NULL,
    status_text     TEXT,
    scores_json     TEXT NOT NULL,
    current_rr      DOUBLE PRECISION,
    target          INT,
    required_rr     DOUBLE PRECISION,
    fetched_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (match_id, seq)
);

CREATE INDEX IF NOT EXISTS idx_real_snapshots_match_seq ON real_match_snapshots (match_id, seq);

-- Persistent, multi-instance shared provider API quota tracking
CREATE TABLE IF NOT EXISTS provider_quota (
    provider         VARCHAR(64) NOT NULL,
    quota_date_ist   DATE NOT NULL,
    hits_used        INT NOT NULL DEFAULT 0,
    hits_limit       INT NOT NULL DEFAULT 90,
    last_success_at  TIMESTAMPTZ,
    last_error       TEXT,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (provider, quota_date_ist)
);

-- Shared persistent scorecard cache (survives restarts & shared across app instances)
CREATE TABLE IF NOT EXISTS real_match_scorecard_cache (
    external_id     VARCHAR(128) PRIMARY KEY,
    payload_json    TEXT NOT NULL,
    fetched_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Additional hot-path query indexes
CREATE INDEX IF NOT EXISTS idx_balls_lookup_over ON balls (match_id, game_no, innings, over_no);
CREATE INDEX IF NOT EXISTS idx_chat_match_user_recent ON chat_messages (match_id, user_id, created_at DESC);
