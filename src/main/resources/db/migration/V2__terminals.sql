CREATE TABLE terminals (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    docks INTEGER NOT NULL,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    bike_count INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_terminals_docks CHECK (docks > 0),
    CONSTRAINT ck_terminals_bike_count CHECK (bike_count BETWEEN 0 AND docks),
    CONSTRAINT ck_terminals_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_terminals_longitude CHECK (longitude BETWEEN -180 AND 180)
);
CREATE UNIQUE INDEX uq_terminals_name ON terminals (lower(name));
