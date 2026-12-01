-- Rental plans and the waiting list (SCRUM-51). A user has at most one active plan or one waiting request (BR-12),
-- also under concurrent requests: the partial unique indexes per table, and the user's row locked across both.
CREATE TABLE rental_plans (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    bike_id VARCHAR(64) NOT NULL REFERENCES bikes (id),
    plan_type VARCHAR(16) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    price NUMERIC(10, 2) NOT NULL CONSTRAINT ck_plans_price CHECK (price >= 0),
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_plans_dates CHECK (end_date >= start_date)
);

CREATE UNIQUE INDEX uq_plans_active_user ON rental_plans (user_id) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX uq_plans_active_bike ON rental_plans (bike_id) WHERE status = 'ACTIVE';

CREATE TABLE waiting_list_requests (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    plan_type VARCHAR(16) NOT NULL,
    bike_type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    requested_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_waiting_active_user ON waiting_list_requests (user_id) WHERE status IN ('WAITING', 'OFFERED');
CREATE INDEX idx_waiting_bike_type ON waiting_list_requests (bike_type, requested_at) WHERE status = 'WAITING';

-- A plan holder rides their own bike without a reservation (BR-13); such a ride is not fined for overtime (BR-19).
ALTER TABLE rides ADD COLUMN plan_id VARCHAR(64) REFERENCES rental_plans (id);
