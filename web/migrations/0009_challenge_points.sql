-- Weekly Challenge points (up to 100 a day). NULL means the score came from an app
-- version that only sends day counts; the leaderboard then derives points from those.
ALTER TABLE challenge_weekly_scores ADD COLUMN activity_points INTEGER
  CHECK (activity_points IS NULL OR activity_points BETWEEN 0 AND 175);
ALTER TABLE challenge_weekly_scores ADD COLUMN nutrition_points INTEGER
  CHECK (nutrition_points IS NULL OR nutrition_points BETWEEN 0 AND 280);
ALTER TABLE challenge_weekly_scores ADD COLUMN consistency_points INTEGER
  CHECK (consistency_points IS NULL OR consistency_points BETWEEN 0 AND 140);
ALTER TABLE challenge_weekly_scores ADD COLUMN hydration_points INTEGER
  CHECK (hydration_points IS NULL OR hydration_points BETWEEN 0 AND 105);
-- When the current points were first reached; decides places between equal scores.
ALTER TABLE challenge_weekly_scores ADD COLUMN points_updated_at TEXT;
-- Overall place at the last midnight UTC, for "up 2 since yesterday".
ALTER TABLE challenge_weekly_scores ADD COLUMN previous_rank INTEGER;
