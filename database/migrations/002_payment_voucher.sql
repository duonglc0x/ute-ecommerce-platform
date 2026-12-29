-- Apply once after 001 on the existing schema. Do not rerun on a fresh installation.
CREATE TABLE cod_receipts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, payment_id BIGINT NOT NULL, shop_order_id BIGINT NOT NULL UNIQUE,
 collected_by BIGINT NOT NULL, amount DECIMAL(15,2) NOT NULL, collected_at DATETIME(6) NOT NULL,
 FOREIGN KEY(payment_id) REFERENCES payments(id), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
 FOREIGN KEY(collected_by) REFERENCES users(id), CHECK(amount>=0)
) ENGINE=InnoDB;

CREATE TABLE casso_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, provider_transaction_id VARCHAR(64) NOT NULL UNIQUE,
 payment_code VARCHAR(30), bank_reference VARCHAR(255), account_suffix VARCHAR(4),
 amount DECIMAL(22,2), outcome VARCHAR(64) NOT NULL,
 received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), INDEX ix_casso_payment(payment_code,received_at)
) ENGINE=InnoDB;
