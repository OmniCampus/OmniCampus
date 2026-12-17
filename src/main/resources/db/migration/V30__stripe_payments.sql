-- Stripe test mode: reference the gateway objects without storing card data.
ALTER TABLE payment_cards ADD COLUMN customer_id VARCHAR(64);
ALTER TABLE payments ADD COLUMN gateway_reference VARCHAR(128);
ALTER TABLE payments ADD COLUMN payment_method VARCHAR(128);
