-- Stripe test mode (SCRUM-??): reference the gateway objects without storing card data.
ALTER TABLE payment_cards ADD COLUMN customer_id VARCHAR(64);
ALTER TABLE payments ADD COLUMN gateway_reference VARCHAR(128);
