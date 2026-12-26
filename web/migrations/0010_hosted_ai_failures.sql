-- How often hosted AI failed, so the maintainer hears about an outage. Counts only:
-- nothing here says who was affected or what they sent.
CREATE TABLE IF NOT EXISTS hosted_ai_failures (
  day TEXT NOT NULL,
  area TEXT NOT NULL,
  country TEXT NOT NULL,
  reason TEXT NOT NULL,
  failures INTEGER NOT NULL DEFAULT 1 CHECK (failures > 0),
  PRIMARY KEY (day, area, country, reason)
) WITHOUT ROWID;
