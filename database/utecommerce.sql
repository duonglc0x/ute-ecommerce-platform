-- UTECommerce | MySQL 8.0.16+ | schema only, no seed data
-- Marketplace: one shop per owner; one default SKU for products without options.
-- Run once on an empty database. No DROP statements.
CREATE DATABASE IF NOT EXISTS utecommerce CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE utecommerce;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

CREATE TABLE users (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, email VARCHAR(255) NOT NULL UNIQUE,
 password_hash VARCHAR(255) NOT NULL, full_name VARCHAR(255) NOT NULL, phone VARCHAR(20),
 avatar_url VARCHAR(500), avatar_public_id VARCHAR(255), status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
 email_verified BOOLEAN NOT NULL DEFAULT FALSE,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 CHECK(status IN ('ACTIVE','INACTIVE','BANNED','PENDING'))
) ENGINE=InnoDB;
CREATE TABLE roles (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(50) NOT NULL UNIQUE, description VARCHAR(255)
) ENGINE=InnoDB;
CREATE TABLE user_roles (
 user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, assigned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(user_id,role_id), FOREIGN KEY(user_id) REFERENCES users(id), FOREIGN KEY(role_id) REFERENCES roles(id)
) ENGINE=InnoDB;
CREATE TABLE refresh_tokens (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, token_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 expires_at DATETIME(6) NOT NULL, revoked_at DATETIME(6), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(user_id) REFERENCES users(id), INDEX ix_refresh_expiry(expires_at)
) ENGINE=InnoDB;
CREATE TABLE verification_tokens (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, token_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 purpose VARCHAR(30) NOT NULL, expires_at DATETIME(6) NOT NULL, used_at DATETIME(6), attempts INT NOT NULL DEFAULT 0,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(user_id) REFERENCES users(id),
 INDEX ix_verification_user(user_id,purpose,expires_at), CHECK(attempts>=0)
) ENGINE=InnoDB;
CREATE TABLE shops (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, owner_id BIGINT NOT NULL UNIQUE, name VARCHAR(255) NOT NULL, slug VARCHAR(255) NOT NULL UNIQUE,
 description TEXT, logo_url VARCHAR(500), logo_public_id VARCHAR(255), banner_url VARCHAR(500), banner_public_id VARCHAR(255),
 phone VARCHAR(20), address VARCHAR(500), status VARCHAR(30) NOT NULL DEFAULT 'PENDING', rejection_reason TEXT,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(owner_id) REFERENCES users(id), CHECK(status IN ('PENDING','ACTIVE','REJECTED','SUSPENDED'))
) ENGINE=InnoDB;
CREATE TABLE shop_bank_accounts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_id BIGINT NOT NULL, bank_name VARCHAR(150) NOT NULL,
 account_number VARCHAR(64) NOT NULL, account_holder VARCHAR(255) NOT NULL, is_default BOOLEAN NOT NULL DEFAULT FALSE,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(shop_id) REFERENCES shops(id), UNIQUE(shop_id,bank_name,account_number)
) ENGINE=InnoDB;
CREATE TABLE categories (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, parent_id BIGINT, name VARCHAR(255) NOT NULL, slug VARCHAR(255) NOT NULL UNIQUE,
 description TEXT, image_url VARCHAR(500), image_public_id VARCHAR(255), status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(parent_id) REFERENCES categories(id)
) ENGINE=InnoDB;
CREATE TABLE commission_configs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_id BIGINT, category_id BIGINT, rate DECIMAL(5,2) NOT NULL,
 effective_from DATETIME(6) NOT NULL, effective_to DATETIME(6), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(shop_id) REFERENCES shops(id), FOREIGN KEY(category_id) REFERENCES categories(id),
 CHECK(rate BETWEEN 0 AND 100), CHECK(effective_to IS NULL OR effective_to>effective_from)
) ENGINE=InnoDB;
CREATE TABLE brands (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(255) NOT NULL, slug VARCHAR(255) NOT NULL UNIQUE,
 description TEXT, logo_url VARCHAR(500), logo_public_id VARCHAR(255), status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB;
CREATE TABLE products (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_id BIGINT NOT NULL, category_id BIGINT NOT NULL, brand_id BIGINT,
 name VARCHAR(255) NOT NULL, slug VARCHAR(255) NOT NULL UNIQUE, description LONGTEXT, short_description VARCHAR(1000),
 status VARCHAR(30) NOT NULL DEFAULT 'DRAFT', approval_status VARCHAR(30) NOT NULL DEFAULT 'PENDING', rejection_reason TEXT,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6), deleted_at DATETIME(6),
 FOREIGN KEY(shop_id) REFERENCES shops(id), FOREIGN KEY(category_id) REFERENCES categories(id), FOREIGN KEY(brand_id) REFERENCES brands(id),
 INDEX ix_products_catalog(category_id,status,approval_status), INDEX ix_products_shop(shop_id,status),
 CHECK(status IN ('DRAFT','ACTIVE','INACTIVE','ARCHIVED')), CHECK(approval_status IN ('PENDING','APPROVED','REJECTED'))
) ENGINE=InnoDB;
CREATE TABLE product_images (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, product_id BIGINT NOT NULL, image_url VARCHAR(500) NOT NULL, public_id VARCHAR(255) NOT NULL,
 is_primary BOOLEAN NOT NULL DEFAULT FALSE, sort_order INT NOT NULL DEFAULT 0,
 primary_product_id BIGINT GENERATED ALWAYS AS (CASE WHEN is_primary=1 THEN product_id ELSE NULL END) STORED UNIQUE,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(product_id) REFERENCES products(id), INDEX ix_product_images(product_id,sort_order)
) ENGINE=InnoDB;
CREATE TABLE product_variants (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, product_id BIGINT NOT NULL, sku VARCHAR(100) NOT NULL UNIQUE, name VARCHAR(255),
 price DECIMAL(15,2) NOT NULL, original_price DECIMAL(15,2), stock_quantity INT NOT NULL DEFAULT 0, reserved_quantity INT NOT NULL DEFAULT 0,
 weight_gram INT, image_url VARCHAR(500), image_public_id VARCHAR(255), status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE', version BIGINT NOT NULL DEFAULT 0,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(product_id) REFERENCES products(id), INDEX ix_variants_product(product_id,status),
 CHECK(price>=0), CHECK(original_price IS NULL OR original_price>=price), CHECK(stock_quantity>=0 AND reserved_quantity BETWEEN 0 AND stock_quantity), CHECK(weight_gram IS NULL OR weight_gram>=0)
) ENGINE=InnoDB;
CREATE TABLE attributes (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(255) NOT NULL, code VARCHAR(100) NOT NULL UNIQUE, display_type VARCHAR(30) NOT NULL DEFAULT 'TEXT'
) ENGINE=InnoDB;
CREATE TABLE attribute_values (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, attribute_id BIGINT NOT NULL, value VARCHAR(255) NOT NULL, display_value VARCHAR(255),
 FOREIGN KEY(attribute_id) REFERENCES attributes(id), UNIQUE(attribute_id,value), UNIQUE(id,attribute_id)
) ENGINE=InnoDB;
CREATE TABLE variant_attribute_values (
 variant_id BIGINT NOT NULL, attribute_value_id BIGINT NOT NULL, attribute_id BIGINT NOT NULL,
 PRIMARY KEY(variant_id,attribute_value_id), UNIQUE(variant_id,attribute_id), FOREIGN KEY(variant_id) REFERENCES product_variants(id),
 FOREIGN KEY(attribute_value_id,attribute_id) REFERENCES attribute_values(id,attribute_id)
) ENGINE=InnoDB;
CREATE TABLE product_specifications (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, product_id BIGINT NOT NULL, name VARCHAR(255) NOT NULL, value TEXT NOT NULL, sort_order INT NOT NULL DEFAULT 0,
 FOREIGN KEY(product_id) REFERENCES products(id), UNIQUE(product_id,name)
) ENGINE=InnoDB;
CREATE TABLE carts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL UNIQUE, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6), FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
CREATE TABLE cart_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, cart_id BIGINT NOT NULL, variant_id BIGINT NOT NULL, quantity INT NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(cart_id) REFERENCES carts(id) ON DELETE CASCADE, FOREIGN KEY(variant_id) REFERENCES product_variants(id), UNIQUE(cart_id,variant_id), CHECK(quantity>0)
) ENGINE=InnoDB;
CREATE TABLE addresses (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, receiver_name VARCHAR(255) NOT NULL, receiver_phone VARCHAR(20) NOT NULL,
 province VARCHAR(100) NOT NULL, district VARCHAR(100), ward VARCHAR(100) NOT NULL, address_detail VARCHAR(500) NOT NULL, is_default BOOLEAN NOT NULL DEFAULT FALSE,
 default_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN is_default=1 THEN user_id ELSE NULL END) STORED UNIQUE,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6), FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
CREATE TABLE orders (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, order_code VARCHAR(50) NOT NULL UNIQUE, user_id BIGINT NOT NULL,
 request_key VARCHAR(36), request_hash VARCHAR(64), UNIQUE KEY uk_order_user_request(user_id,request_key),
 receiver_name VARCHAR(255) NOT NULL, receiver_phone VARCHAR(20) NOT NULL, province VARCHAR(100) NOT NULL, ward VARCHAR(100) NOT NULL, district VARCHAR(100), address_detail VARCHAR(500) NOT NULL,
 subtotal DECIMAL(15,2) NOT NULL, shipping_fee DECIMAL(15,2) NOT NULL DEFAULT 0, discount_amount DECIMAL(15,2) NOT NULL DEFAULT 0, total_amount DECIMAL(15,2) NOT NULL,
 payment_method VARCHAR(30) NOT NULL, payment_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(user_id) REFERENCES users(id), INDEX ix_orders_user(user_id,created_at), CHECK(subtotal>=0 AND shipping_fee>=0 AND discount_amount>=0 AND total_amount>=0), CHECK(total_amount=subtotal+shipping_fee-discount_amount)
) ENGINE=InnoDB;
CREATE TABLE shop_orders (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_code VARCHAR(50) NOT NULL UNIQUE, order_id BIGINT NOT NULL, shop_id BIGINT NOT NULL,
 subtotal DECIMAL(15,2) NOT NULL, shipping_fee DECIMAL(15,2) NOT NULL DEFAULT 0, shop_discount DECIMAL(15,2) NOT NULL DEFAULT 0, platform_discount DECIMAL(15,2) NOT NULL DEFAULT 0,
 commission_amount DECIMAL(15,2) NOT NULL DEFAULT 0, total_amount DECIMAL(15,2) NOT NULL, seller_revenue DECIMAL(15,2) NOT NULL DEFAULT 0,
 status VARCHAR(30) NOT NULL DEFAULT 'PENDING', note TEXT, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_id) REFERENCES orders(id), FOREIGN KEY(shop_id) REFERENCES shops(id), UNIQUE(order_id,shop_id), INDEX ix_shop_orders_status(shop_id,status,created_at),
 CHECK(subtotal>=0 AND shipping_fee>=0 AND shop_discount>=0 AND platform_discount>=0 AND commission_amount>=0 AND total_amount>=0 AND seller_revenue>=0),
 CHECK(total_amount=subtotal+shipping_fee-shop_discount-platform_discount), CHECK(status IN ('PENDING','CONFIRMED','PROCESSING','SHIPPING','DELIVERED','COMPLETED','CANCELLED','RETURNED'))
) ENGINE=InnoDB;
CREATE TABLE order_items (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_id BIGINT NOT NULL, variant_id BIGINT NOT NULL, product_name VARCHAR(255) NOT NULL, variant_name VARCHAR(255), sku VARCHAR(100) NOT NULL, image_url VARCHAR(500),
 unit_price DECIMAL(15,2) NOT NULL, quantity INT NOT NULL, commission_rate DECIMAL(5,2) NOT NULL DEFAULT 0, commission_amount DECIMAL(15,2) NOT NULL DEFAULT 0, total_price DECIMAL(15,2) NOT NULL,
 FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), FOREIGN KEY(variant_id) REFERENCES product_variants(id), UNIQUE(shop_order_id,variant_id),
 CHECK(unit_price>=0 AND quantity>0 AND commission_rate BETWEEN 0 AND 100 AND commission_amount>=0), CHECK(total_price=unit_price*quantity)
) ENGINE=InnoDB;
CREATE TABLE order_status_history (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_id BIGINT NOT NULL, changed_by BIGINT, old_status VARCHAR(30), new_status VARCHAR(30) NOT NULL, note TEXT,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), FOREIGN KEY(changed_by) REFERENCES users(id), INDEX ix_order_history(shop_order_id,created_at)
) ENGINE=InnoDB;
CREATE TABLE order_cancel_requests (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_id BIGINT NOT NULL, requested_by BIGINT NOT NULL, reviewed_by BIGINT, reason TEXT NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'PENDING', response_note TEXT,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), reviewed_at DATETIME(6), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), FOREIGN KEY(requested_by) REFERENCES users(id), FOREIGN KEY(reviewed_by) REFERENCES users(id), CHECK(status IN ('PENDING','APPROVED','REJECTED','CANCELLED'))
) ENGINE=InnoDB;
CREATE TABLE inventory_transactions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, variant_id BIGINT NOT NULL, order_item_id BIGINT, created_by BIGINT, transaction_type VARCHAR(30) NOT NULL,
 quantity_delta INT NOT NULL, stock_before INT NOT NULL, stock_after INT NOT NULL, note TEXT, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(variant_id) REFERENCES product_variants(id), FOREIGN KEY(order_item_id) REFERENCES order_items(id), FOREIGN KEY(created_by) REFERENCES users(id), INDEX ix_inventory_history(variant_id,created_at), CHECK(stock_before>=0 AND stock_after>=0 AND stock_after=stock_before+quantity_delta)
) ENGINE=InnoDB;
CREATE TABLE stock_reservations (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, order_item_id BIGINT NOT NULL UNIQUE, quantity INT NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'HELD', expires_at DATETIME(6) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_item_id) REFERENCES order_items(id), INDEX ix_reservation_expiry(status,expires_at), CHECK(quantity>0), CHECK(status IN ('HELD','CONSUMED','RELEASED','EXPIRED'))
) ENGINE=InnoDB;
CREATE TABLE payments (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, order_id BIGINT NOT NULL, transaction_code VARCHAR(100) NOT NULL UNIQUE, provider_transaction_id VARCHAR(255), provider VARCHAR(50) NOT NULL DEFAULT 'INTERNAL', method VARCHAR(30) NOT NULL,
 amount DECIMAL(15,2) NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'PENDING', paid_at DATETIME(6), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(order_id) REFERENCES orders(id), UNIQUE(provider,provider_transaction_id), INDEX ix_payment_order(order_id,status), CHECK(amount>=0), CHECK(status IN ('PENDING','SUCCESS','FAILED','CANCELLED','PARTIALLY_REFUNDED','REFUNDED'))
) ENGINE=InnoDB;
CREATE TABLE payment_sessions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, payment_id BIGINT NOT NULL, session_code VARCHAR(100) NOT NULL UNIQUE, checkout_url TEXT, status VARCHAR(30) NOT NULL DEFAULT 'PENDING', expires_at DATETIME(6) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(payment_id) REFERENCES payments(id), INDEX ix_payment_session_expiry(status,expires_at)
) ENGINE=InnoDB;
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
CREATE TABLE refunds (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, payment_id BIGINT NOT NULL, shop_order_id BIGINT NOT NULL, refund_code VARCHAR(100) NOT NULL UNIQUE, provider_refund_id VARCHAR(255), amount DECIMAL(15,2) NOT NULL, reason TEXT, status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), refunded_at DATETIME(6), FOREIGN KEY(payment_id) REFERENCES payments(id), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), CHECK(amount>0)
) ENGINE=InnoDB;
CREATE TABLE seller_payouts (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_id BIGINT NOT NULL UNIQUE, bank_account_id BIGINT NOT NULL, payout_code VARCHAR(100) NOT NULL UNIQUE,
 bank_name VARCHAR(150) NOT NULL, account_number VARCHAR(64) NOT NULL, account_holder VARCHAR(255) NOT NULL, amount DECIMAL(15,2) NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'PENDING', transaction_reference VARCHAR(255),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), paid_at DATETIME(6), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), FOREIGN KEY(bank_account_id) REFERENCES shop_bank_accounts(id), CHECK(amount>=0)
) ENGINE=InnoDB;
CREATE TABLE shipping_providers (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, code VARCHAR(50) NOT NULL UNIQUE, name VARCHAR(255) NOT NULL, tracking_url VARCHAR(500), status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE'
) ENGINE=InnoDB;
CREATE TABLE shipments (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_order_id BIGINT NOT NULL UNIQUE, provider_id BIGINT NOT NULL, tracking_number VARCHAR(100), status VARCHAR(30) NOT NULL DEFAULT 'PENDING', shipping_fee DECIMAL(15,2) NOT NULL DEFAULT 0,
 shipped_at DATETIME(6), delivered_at DATETIME(6), created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id), FOREIGN KEY(provider_id) REFERENCES shipping_providers(id), UNIQUE(provider_id,tracking_number), CHECK(shipping_fee>=0)
) ENGINE=InnoDB;
CREATE TABLE shipment_tracking (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shipment_id BIGINT NOT NULL, status VARCHAR(30) NOT NULL, location VARCHAR(255), description TEXT, event_at DATETIME(6) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(shipment_id) REFERENCES shipments(id), INDEX ix_tracking_history(shipment_id,event_at)
) ENGINE=InnoDB;
CREATE TABLE vouchers (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_id BIGINT, code VARCHAR(50) NOT NULL UNIQUE, name VARCHAR(255) NOT NULL,
 voucher_type VARCHAR(30) NOT NULL, discount_type VARCHAR(30) NOT NULL, discount_value DECIMAL(15,2) NOT NULL, max_discount DECIMAL(15,2), min_order_value DECIMAL(15,2) NOT NULL DEFAULT 0,
 usage_limit INT, per_user_limit INT NOT NULL DEFAULT 1, start_at DATETIME(6) NOT NULL, end_at DATETIME(6) NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
 FOREIGN KEY(shop_id) REFERENCES shops(id), INDEX ix_voucher_active(status,start_at,end_at), CHECK(discount_type IN ('FIXED','PERCENT')), CHECK(discount_value>0 AND (discount_type<>'PERCENT' OR discount_value<=100)), CHECK(max_discount IS NULL OR max_discount>=0), CHECK(min_order_value>=0 AND per_user_limit>0), CHECK(usage_limit IS NULL OR usage_limit>0), CHECK(end_at>start_at)
) ENGINE=InnoDB;
CREATE TABLE voucher_usages (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, voucher_id BIGINT NOT NULL, user_id BIGINT NOT NULL, order_id BIGINT NOT NULL, shop_order_id BIGINT,
 discount_amount DECIMAL(15,2) NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'APPLIED', used_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 scope_id BIGINT GENERATED ALWAYS AS (COALESCE(shop_order_id,0)) STORED,
 FOREIGN KEY(voucher_id) REFERENCES vouchers(id), FOREIGN KEY(user_id) REFERENCES users(id), FOREIGN KEY(order_id) REFERENCES orders(id), FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
 UNIQUE(voucher_id,order_id,scope_id), INDEX ix_voucher_user(voucher_id,user_id,status), CHECK(discount_amount>=0)
) ENGINE=InnoDB;
CREATE TABLE voucher_products (
 voucher_id BIGINT NOT NULL, product_id BIGINT NOT NULL, PRIMARY KEY(voucher_id,product_id), FOREIGN KEY(voucher_id) REFERENCES vouchers(id), FOREIGN KEY(product_id) REFERENCES products(id)
) ENGINE=InnoDB;
CREATE TABLE reviews (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, order_item_id BIGINT NOT NULL UNIQUE, user_id BIGINT NOT NULL, rating TINYINT NOT NULL, comment TEXT, seller_reply TEXT, replied_at DATETIME(6), status VARCHAR(30) NOT NULL DEFAULT 'VISIBLE',
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6), FOREIGN KEY(order_item_id) REFERENCES order_items(id), FOREIGN KEY(user_id) REFERENCES users(id), CHECK(rating BETWEEN 1 AND 5)
) ENGINE=InnoDB;
CREATE TABLE review_media (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, review_id BIGINT NOT NULL, media_type VARCHAR(20) NOT NULL, media_url VARCHAR(500) NOT NULL, cloudinary_public_id VARCHAR(255) NOT NULL, sort_order INT NOT NULL DEFAULT 0,
 FOREIGN KEY(review_id) REFERENCES reviews(id), CHECK(media_type IN ('IMAGE','VIDEO'))
) ENGINE=InnoDB;
CREATE TABLE conversations (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, shop_id BIGINT NOT NULL, customer_id BIGINT NOT NULL, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
 FOREIGN KEY(shop_id) REFERENCES shops(id), FOREIGN KEY(customer_id) REFERENCES users(id), UNIQUE(shop_id,customer_id)
) ENGINE=InnoDB;
CREATE TABLE conversation_members (
 conversation_id BIGINT NOT NULL, user_id BIGINT NOT NULL, last_read_at DATETIME(6), joined_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(conversation_id,user_id), FOREIGN KEY(conversation_id) REFERENCES conversations(id), FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
CREATE TABLE messages (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id BIGINT NOT NULL, sender_id BIGINT NOT NULL, content TEXT, message_type VARCHAR(30) NOT NULL DEFAULT 'TEXT', media_url VARCHAR(500), media_public_id VARCHAR(255),
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), FOREIGN KEY(conversation_id,sender_id) REFERENCES conversation_members(conversation_id,user_id), INDEX ix_messages_conversation(conversation_id,created_at,id), CHECK(content IS NOT NULL OR media_url IS NOT NULL)
) ENGINE=InnoDB;
CREATE TABLE notifications (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, title VARCHAR(255) NOT NULL, content TEXT, type VARCHAR(50) NOT NULL, target_url VARCHAR(500), is_read BOOLEAN NOT NULL DEFAULT FALSE,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), read_at DATETIME(6), FOREIGN KEY(user_id) REFERENCES users(id), INDEX ix_notifications_user(user_id,is_read,created_at)
) ENGINE=InnoDB;
CREATE TABLE wishlists (
 user_id BIGINT NOT NULL, product_id BIGINT NOT NULL, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), PRIMARY KEY(user_id,product_id), FOREIGN KEY(user_id) REFERENCES users(id), FOREIGN KEY(product_id) REFERENCES products(id)
) ENGINE=InnoDB;
CREATE TABLE product_views (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, product_id BIGINT NOT NULL, viewed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), view_count BIGINT NOT NULL DEFAULT 1,
 FOREIGN KEY(user_id) REFERENCES users(id), FOREIGN KEY(product_id) REFERENCES products(id), UNIQUE(user_id,product_id), INDEX ix_views_user(user_id,viewed_at), CHECK(view_count>0)
) ENGINE=InnoDB;
CREATE TABLE audit_logs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, action VARCHAR(100) NOT NULL, entity_type VARCHAR(100) NOT NULL, entity_id BIGINT, old_data JSON, new_data JSON, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(user_id) REFERENCES users(id), INDEX ix_audit_entity(entity_type,entity_id,created_at)
) ENGINE=InnoDB;
CREATE TABLE banners (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(255) NOT NULL, image_url VARCHAR(500) NOT NULL, image_public_id VARCHAR(255) NOT NULL, target_url VARCHAR(500), sort_order INT NOT NULL DEFAULT 0,
 start_at DATETIME(6), end_at DATETIME(6), status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE', created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), CHECK(start_at IS NULL OR end_at IS NULL OR end_at>start_at)
) ENGINE=InnoDB;
CREATE TABLE system_settings (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, setting_key VARCHAR(150) NOT NULL UNIQUE, setting_value TEXT NOT NULL, description VARCHAR(500), updated_by BIGINT,
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6), FOREIGN KEY(updated_by) REFERENCES users(id)
) ENGINE=InnoDB;
-- Service-layer invariants (transactional):
-- Validate shop ownership, role permissions, category cycles, unique variant combinations,
-- order totals across tables, order/payment/refund transitions and refund limits,
-- voucher eligibility/usage limits, review ownership and delivery status,
-- payout bank account ownership, and conversation membership eligibility.
-- Stock reservation and stock counters must be updated atomically; lock variant rows or use version.
-- Do not store credentials, payment secrets, raw tokens or sensitive audit payloads.
-- Bootstrap CUSTOMER, SELLER, MANAGER and ADMIN separately (see seed.sql for development).
