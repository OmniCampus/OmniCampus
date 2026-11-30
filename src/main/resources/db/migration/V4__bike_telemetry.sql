-- Last known telemetry of each bike (SCRUM-81). Only the latest reading is kept; it stays empty until the
-- bike first reports, so a new bike is not offered for use before its telemetry arrives (BR-04).
ALTER TABLE bikes
    ADD COLUMN battery_pct INTEGER CONSTRAINT ck_bikes_battery_pct CHECK (battery_pct BETWEEN 0 AND 100),
    ADD COLUMN charging BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN latitude DOUBLE PRECISION,
    ADD COLUMN longitude DOUBLE PRECISION,
    ADD COLUMN locked BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN last_telemetry_at TIMESTAMP WITH TIME ZONE;
