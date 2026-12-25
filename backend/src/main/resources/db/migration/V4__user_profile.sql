-- Additive-only user profile fields (safe for existing Neon users; zero drops or resets).

ALTER TABLE users ADD COLUMN IF NOT EXISTS username VARCHAR(32);
ALTER TABLE users ADD COLUMN IF NOT EXISTS bio VARCHAR(280);
ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_preset VARCHAR(32) NOT NULL DEFAULT 'initials';
ALTER TABLE users ADD COLUMN IF NOT EXISTS favourite_team VARCHAR(80);
ALTER TABLE users ADD COLUMN IF NOT EXISTS country VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS favourite_format VARCHAR(16);
ALTER TABLE users ADD COLUMN IF NOT EXISTS notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_users_username_lower
    ON users (LOWER(username))
    WHERE username IS NOT NULL;
