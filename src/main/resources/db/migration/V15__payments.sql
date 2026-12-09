-- Paying fines through the payment gateway (SCRUM-61, BR-25). A user's card is kept only as the gateway's token.
CREATE TABLE payment_cards (
    user_id VARCHAR(64) PRIMARY KEY REFERENCES app_users (id),
    card_token VARCHAR(64) NOT NULL,
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Every attempt to charge a fine, whatever its answer; a fine is paid by at most one authorised payment.
CREATE TABLE payments (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL REFERENCES app_users (id),
    fine_id VARCHAR(64) NOT NULL REFERENCES fines (id),
    amount NUMERIC(10, 2) NOT NULL CONSTRAINT ck_payments_amount CHECK (amount > 0),
    idempotency_key VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX uq_payments_fine_authorised ON payments (fine_id) WHERE status = 'AUTHORISED';
CREATE INDEX idx_payments_fine ON payments (fine_id, status);
