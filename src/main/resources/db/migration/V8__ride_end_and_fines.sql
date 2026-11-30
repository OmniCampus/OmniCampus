-- Ending a ride at a terminal (SCRUM-47): where and when it ended, and its overtime in started minutes.
ALTER TABLE rides
    ADD COLUMN ended_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN to_terminal_id VARCHAR(64) REFERENCES terminals (id),
    ADD COLUMN overtime_minutes INTEGER CONSTRAINT ck_rides_overtime CHECK (overtime_minutes >= 0),
    ADD CONSTRAINT ck_rides_ended CHECK ((status = 'ENDED') = (ended_at IS NOT NULL AND to_terminal_id IS NOT NULL
        AND overtime_minutes IS NOT NULL));

-- Fines (payments module). The overtime fine of a ride (BR-19) is created when the ride ends; one per ride.
CREATE TABLE fines (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    type VARCHAR(16) NOT NULL,
    amount NUMERIC(10, 2) NOT NULL CONSTRAINT ck_fines_amount CHECK (amount > 0),
    reason VARCHAR(255) NOT NULL,
    ride_id VARCHAR(64) REFERENCES rides (id),
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_fines_overtime_ride ON fines (ride_id) WHERE type = 'OVERTIME';
CREATE INDEX idx_fines_user ON fines (user_id, created_at);
