-- MySQL 8. Select the target development schema first. No external tracking URLs.
-- Preserve names, links and activation decisions if an operator already added a code.
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;

INSERT INTO shipping_providers(code, name, status)
SELECT d.code, d.name, 'ACTIVE'
FROM (
    SELECT 'UTE_EXPRESS' AS code, 'UTE Express' AS name
    UNION ALL SELECT 'UTE_STANDARD', 'UTE Standard'
    UNION ALL SELECT 'UTE_LOGISTICS', 'UTE Logistics'
) d
LEFT JOIN shipping_providers p ON p.code = d.code
WHERE p.id IS NULL;
