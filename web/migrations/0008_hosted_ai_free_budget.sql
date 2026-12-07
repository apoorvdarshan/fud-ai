-- Free hosted actions handed out per UTC day across everyone. App user ids are
-- anonymous, so this shared count is what bounds the cost of the free actions.
-- IF NOT EXISTS: the table can be created ahead of the Worker that reads it.
CREATE TABLE IF NOT EXISTS hosted_ai_free_budget (
  day TEXT PRIMARY KEY CHECK (length(day) = 10),
  used INTEGER NOT NULL DEFAULT 0 CHECK (used >= 0)
);
