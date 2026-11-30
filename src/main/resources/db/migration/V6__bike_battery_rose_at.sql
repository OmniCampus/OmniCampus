-- Charging of docked bikes (SCRUM-49, BR-10): when the battery of a docked bike last rose, or it was docked. A dock
-- whose bike stays below 100 % with no rise for 60 minutes is flagged as not charging. Empty for a bike away from a
-- terminal, and for the existing bikes until their next reading.
ALTER TABLE bikes ADD COLUMN battery_rose_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_bikes_battery_rose_at ON bikes (battery_rose_at) WHERE terminal_id IS NOT NULL;
