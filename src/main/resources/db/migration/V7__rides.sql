-- Rides (SCRUM-46): an immediate use of a bike, or the start of a confirmed reservation. The partial unique indexes keep
-- one ride in progress per bike (BR-08) and per user (BR-07) even under concurrent requests; a user's reservation and
-- ride are kept apart by locking the user's row in the services.
CREATE TABLE rides (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    bike_id VARCHAR(64) NOT NULL REFERENCES bikes (id),
    reservation_id VARCHAR(64) REFERENCES reservations (id),
    from_terminal_id VARCHAR(64) NOT NULL REFERENCES terminals (id),
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    due_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(16) NOT NULL,
    CONSTRAINT ck_rides_due CHECK (due_at > started_at)
);

CREATE UNIQUE INDEX uq_rides_active_bike ON rides (bike_id) WHERE status = 'IN_PROGRESS';
CREATE UNIQUE INDEX uq_rides_active_user ON rides (user_id) WHERE status = 'IN_PROGRESS';
CREATE INDEX idx_rides_user ON rides (user_id, started_at);
CREATE UNIQUE INDEX uq_rides_reservation ON rides (reservation_id) WHERE reservation_id IS NOT NULL;
