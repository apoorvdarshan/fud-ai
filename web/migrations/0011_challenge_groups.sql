-- Private challenge groups (shared/challenge/GROUPS.md). Only adds things: the Worker
-- from before this migration keeps working on the new schema.
PRAGMA foreign_keys = ON;

-- 0 leaves the person out of every public ranking and count.
ALTER TABLE challenge_participants ADD COLUMN public_leaderboard INTEGER NOT NULL DEFAULT 1
  CHECK (public_leaderboard IN (0, 1));

CREATE TABLE challenge_groups (
  group_id TEXT PRIMARY KEY,
  name TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 40),
  code TEXT NOT NULL UNIQUE CHECK (length(code) = 10),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

-- The owner is always the member with the lowest membership_id, so a group is handed over
-- by the row going away, however that happens. A new row always gets a higher id than the
-- ones there are.
CREATE TABLE challenge_group_members (
  membership_id INTEGER PRIMARY KEY,
  group_id TEXT NOT NULL REFERENCES challenge_groups(group_id) ON DELETE CASCADE,
  participant_id TEXT NOT NULL REFERENCES challenge_participants(participant_id) ON DELETE CASCADE,
  joined_at TEXT NOT NULL,
  UNIQUE (group_id, participant_id)
);

CREATE INDEX challenge_group_members_participant_idx
  ON challenge_group_members(participant_id);
