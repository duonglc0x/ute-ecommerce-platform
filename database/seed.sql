-- UTECommerce development accounts. Run after database/utecommerce.sql.
-- Optional demo data: run seed-demo.sql, then seed-payment-voucher.sql.
-- Local development only: change these credentials before exposing the app.
-- Shared initial password: Welcome@UTE2026
-- admin@utecommerce.local | manager@utecommerce.local | seller@utecommerce.local | customer@utecommerce.local
USE utecommerce;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

START TRANSACTION;

INSERT INTO roles (name, description) VALUES
 ('ADMIN', 'Quản trị sàn'),
 ('MANAGER', 'Quản lý vận hành sàn thương mại điện tử'),
 ('SELLER', 'Người bán'),
 ('CUSTOMER', 'Khách hàng')
ON DUPLICATE KEY UPDATE description = VALUES(description);

-- Never promote an account that already owned the demo email.
INSERT IGNORE INTO users (email, password_hash, full_name, status, email_verified)
VALUES ('manager@utecommerce.local', '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.', 'Quản lý vận hành UTECommerce', 'ACTIVE', TRUE);
SET @manager_created = ROW_COUNT();
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.name = 'MANAGER'
WHERE u.email = 'manager@utecommerce.local' AND @manager_created = 1;

INSERT IGNORE INTO users (email, password_hash, full_name, status, email_verified) VALUES
 ('admin@utecommerce.local', '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.', 'Quản trị UTECommerce', 'ACTIVE', TRUE),
 ('seller@utecommerce.local', '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.', 'Người bán UTECommerce', 'ACTIVE', TRUE),
 ('customer@utecommerce.local', '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.', 'Khách hàng UTECommerce', 'ACTIVE', TRUE);

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.name = CASE u.email
    WHEN 'admin@utecommerce.local' THEN 'ADMIN'
    WHEN 'seller@utecommerce.local' THEN 'SELLER'
    WHEN 'customer@utecommerce.local' THEN 'CUSTOMER'
END
WHERE u.email IN (
    'admin@utecommerce.local',
    'seller@utecommerce.local',
    'customer@utecommerce.local'
);

INSERT IGNORE INTO shops (owner_id, name, slug, description, status)
SELECT id, 'Cửa hàng UTECommerce', 'utecommerce-default-shop', 'Shop mặc định dùng cho môi trường phát triển.', 'ACTIVE'
FROM users
WHERE email = 'seller@utecommerce.local';

COMMIT;
