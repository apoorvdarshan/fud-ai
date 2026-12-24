-- The opt-in weight study (WEIGHT_STUDY_API.md). Its own database, apart from everything else.
CREATE TABLE study_participants (
  participant_id TEXT PRIMARY KEY,
  token_hash TEXT NOT NULL UNIQUE,
  consent_version INTEGER NOT NULL,
  -- Month only (YYYY-MM): a full date would tell which day "day 0" was.
  joined_month TEXT NOT NULL,
  includes_past INTEGER NOT NULL CHECK (includes_past IN (0, 1)),
  age_range TEXT NOT NULL,
  sex TEXT NOT NULL,
  height_cm INTEGER NOT NULL,
  activity TEXT NOT NULL,
  sharing INTEGER NOT NULL DEFAULT 1 CHECK (sharing IN (0, 1)),
  -- The 28-day period of the last contact, for the live count.
  seen_period INTEGER NOT NULL
) STRICT;

CREATE INDEX study_participants_live ON study_participants (sharing, seen_period);

-- One line per day. NULL means the person didn't log it, never zero.
CREATE TABLE study_days (
  participant_id TEXT NOT NULL REFERENCES study_participants (participant_id) ON DELETE CASCADE,
  day INTEGER NOT NULL,
  weight_kg REAL,
  weigh_minute INTEGER,
  calories INTEGER,
  protein_g REAL,
  carbs_g REAL,
  fat_g REAL,
  fiber_g REAL,
  sodium_mg REAL,
  water_ml INTEGER,
  workout_minutes INTEGER,
  food_logs INTEGER,
  estimated_logs INTEGER,
  PRIMARY KEY (participant_id, day)
) STRICT, WITHOUT ROWID;
