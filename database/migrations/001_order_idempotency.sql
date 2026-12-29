-- Apply once to an existing UTECommerce database before starting the updated application.
-- Legacy orders have NULL keys. New COD orders always store both values.
ALTER TABLE orders
  ADD COLUMN request_key VARCHAR(36) NULL,
  ADD COLUMN request_hash VARCHAR(64) NULL,
  ADD UNIQUE KEY uk_order_user_request (user_id, request_key);
