-- The fine for repeated no-shows (SCRUM-59, BR-21): it names the reservation that was missed, and one reservation is
-- fined at most once.
ALTER TABLE fines
    ADD COLUMN reservation_id VARCHAR(64) REFERENCES reservations (id),
    ADD CONSTRAINT ck_fines_no_show_reservation CHECK (type <> 'NO_SHOW' OR reservation_id IS NOT NULL);

CREATE UNIQUE INDEX uq_fines_no_show_reservation ON fines (reservation_id) WHERE type = 'NO_SHOW';
