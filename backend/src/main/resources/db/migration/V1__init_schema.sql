-- Krikbuzz Live core schema (PostgreSQL)

CREATE TABLE users (
    id              BIGSERIAL PRIMARY KEY,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    name            VARCHAR(120) NOT NULL,
    role            VARCHAR(16) NOT NULL CHECK (role IN ('FAN', 'ADMIN')),
    is_muted        BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));

CREATE TABLE teams (
    id              VARCHAR(32) PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    short_name      VARCHAR(8) NOT NULL,
    primary_color   VARCHAR(16) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE players (
    id              BIGSERIAL PRIMARY KEY,
    team_id         VARCHAR(32) NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    name            VARCHAR(120) NOT NULL,
    role            VARCHAR(32) NOT NULL,
    batting_order   INT NOT NULL,
    bowling_style   VARCHAR(64),
    UNIQUE (team_id, name),
    UNIQUE (team_id, batting_order)
);

CREATE TABLE matches (
    id                  VARCHAR(64) PRIMARY KEY,
    title               VARCHAR(200) NOT NULL,
    team_home_id        VARCHAR(32) NOT NULL REFERENCES teams(id),
    team_away_id        VARCHAR(32) NOT NULL REFERENCES teams(id),
    venue               VARCHAR(200) NOT NULL,
    overs_limit         INT NOT NULL DEFAULT 20,
    status              VARCHAR(24) NOT NULL DEFAULT 'LIVE',
    current_game_no     INT NOT NULL DEFAULT 1,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE games (
    id                      BIGSERIAL PRIMARY KEY,
    match_id                VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    game_no                 INT NOT NULL,
    batting_first_team_id   VARCHAR(32) NOT NULL REFERENCES teams(id),
    status                  VARCHAR(24) NOT NULL DEFAULT 'LIVE',
    winner_team_id          VARCHAR(32) REFERENCES teams(id),
    result_text             VARCHAR(255),
    started_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ended_at                TIMESTAMPTZ,
    UNIQUE (match_id, game_no)
);

CREATE TABLE balls (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    game_no         INT NOT NULL,
    seq             BIGINT NOT NULL,
    innings         INT NOT NULL CHECK (innings IN (1, 2)),
    over_no         INT NOT NULL CHECK (over_no BETWEEN 1 AND 20),
    ball_in_over    INT NOT NULL CHECK (ball_in_over >= 1),
    striker         VARCHAR(120) NOT NULL,
    non_striker     VARCHAR(120) NOT NULL,
    bowler          VARCHAR(120) NOT NULL,
    runs_bat        INT NOT NULL DEFAULT 0 CHECK (runs_bat >= 0),
    extras          INT NOT NULL DEFAULT 0 CHECK (extras >= 0),
    extra_type      VARCHAR(16) NOT NULL DEFAULT 'none'
                    CHECK (extra_type IN ('wide', 'no_ball', 'bye', 'leg_bye', 'none')),
    is_legal        BOOLEAN NOT NULL DEFAULT TRUE,
    wicket_type     VARCHAR(32),
    player_out      VARCHAR(120),
    fielder         VARCHAR(120),
    shot_zone       VARCHAR(32),
    is_free_hit     BOOLEAN NOT NULL DEFAULT FALSE,
    commentary      TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (match_id, seq)
);

CREATE INDEX idx_balls_match_game_seq ON balls (match_id, game_no, seq);
CREATE INDEX idx_balls_match_seq ON balls (match_id, seq);

CREATE TABLE commentary (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    seq             BIGINT NOT NULL,
    ball_hash       VARCHAR(64) NOT NULL,
    lang            VARCHAR(8) NOT NULL DEFAULT 'en',
    line            TEXT NOT NULL,
    source          VARCHAR(16) NOT NULL DEFAULT 'template',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (match_id, seq, lang)
);

CREATE INDEX idx_commentary_hash_lang ON commentary (ball_hash, lang);

CREATE TABLE predictions (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    game_no         INT NOT NULL,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    innings         INT NOT NULL CHECK (innings IN (1, 2)),
    over_no         INT NOT NULL CHECK (over_no BETWEEN 1 AND 20),
    bucket          VARCHAR(8) NOT NULL CHECK (bucket IN ('0-5', '6-10', '11+')),
    actual_runs     INT,
    actual_bucket   VARCHAR(8),
    points          INT,
    status          VARCHAR(16) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'SCORED', 'VOID')),
    scored_at       TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (match_id, game_no, user_id, innings, over_no)
);

CREATE INDEX idx_predictions_target ON predictions (match_id, game_no, innings, over_no, status);
CREATE INDEX idx_predictions_user ON predictions (match_id, user_id, created_at DESC);
CREATE INDEX idx_predictions_scored ON predictions (match_id, status, user_id);

CREATE TABLE chat_messages (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_name       VARCHAR(120) NOT NULL,
    text            VARCHAR(300) NOT NULL,
    is_deleted      BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_by      BIGINT REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chat_match_recent ON chat_messages (match_id, is_deleted, created_at DESC, id DESC);

CREATE TABLE innings_summaries (
    id              BIGSERIAL PRIMARY KEY,
    match_id        VARCHAR(64) NOT NULL REFERENCES matches(id) ON DELETE CASCADE,
    game_no         INT NOT NULL,
    innings         INT NOT NULL CHECK (innings IN (1, 2)),
    summary         TEXT NOT NULL,
    highlights_json TEXT NOT NULL,
    source          VARCHAR(16) NOT NULL DEFAULT 'template',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (match_id, game_no, innings)
);
