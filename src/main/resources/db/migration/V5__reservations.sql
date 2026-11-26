-- Short reservations (SCRUM-45). The partial unique indexes keep one active reservation per bike (BR-08) and per
-- user (BR-07) even under concurrent requests; the statuses of later stories (started, cancelled, no-show) are not
-- active, so they are outside the indexes.
CREATE TABLE reservations (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    bike_id VARCHAR(64) NOT NULL REFERENCES bikes (id),
    start_at TIMESTAMP WITH TIME ZONE NOT NULL,
    end_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_reservations_period CHECK (end_at > start_at)
);

CREATE UNIQUE INDEX uq_reservations_active_bike ON reservations (bike_id) WHERE status = 'CONFIRMED';
CREATE UNIQUE INDEX uq_reservations_active_user ON reservations (user_id) WHERE status = 'CONFIRMED';
CREATE INDEX idx_reservations_user ON reservations (user_id, start_at);
