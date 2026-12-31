-- Run on the target UTECommerce schema. No accounts or grants are created here.
SET NAMES utf8mb4;
INSERT INTO roles (name, description)
VALUES ('MANAGER', 'Quản lý vận hành sàn thương mại điện tử')
ON DUPLICATE KEY UPDATE description = 'Quản lý vận hành sàn thương mại điện tử';
