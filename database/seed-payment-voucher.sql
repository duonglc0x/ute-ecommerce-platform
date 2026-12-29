-- MySQL 8. Development only. Run after adding approved products and stock.
-- Existing codes are preserved, including their limits, schedules and usage history.
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET @voucher_now = UTC_TIMESTAMP(6);
SET @voucher_shop = (
  SELECT MIN(s.id)
  FROM shops s
  JOIN products p ON p.shop_id=s.id
  JOIN categories c ON c.id=p.category_id
  LEFT JOIN brands b ON b.id=p.brand_id
  JOIN product_variants v ON v.product_id=p.id
  WHERE s.status='ACTIVE' AND p.status='ACTIVE' AND p.approval_status='APPROVED'
    AND p.deleted_at IS NULL AND c.status='ACTIVE' AND (b.id IS NULL OR b.status='ACTIVE')
    AND v.status='ACTIVE' AND v.stock_quantity>v.reserved_quantity
);

INSERT INTO vouchers
(shop_id, code, name, voucher_type, discount_type, discount_value, max_discount,
 min_order_value, usage_limit, per_user_limit, start_at, end_at, status)
SELECT NULL, seed_row.code, seed_row.name, 'PLATFORM', seed_row.kind, seed_row.amount,
       seed_row.cap, seed_row.minimum, seed_row.quota, 1, @voucher_now - INTERVAL 10 DAY,
       IF(seed_row.code='EXPIRED10', @voucher_now - INTERVAL 1 DAY, @voucher_now + INTERVAL 30 DAY), 'ACTIVE'
FROM (
  SELECT 'UTE10' AS code, 'Giảm 10% toàn sàn' AS name, 'PERCENT' AS kind,
         10 AS amount, 50000 AS cap, 0 AS minimum, NULL AS quota
  UNION ALL SELECT 'UTE50K', 'Giảm 50.000đ từ 300.000đ', 'FIXED', 50000, NULL, 300000, NULL
  UNION ALL SELECT 'EXPIRED10', 'Mã hết hạn', 'PERCENT', 10, NULL, 0, NULL
  UNION ALL SELECT 'LIMIT1', 'Chỉ một lượt toàn sàn', 'PERCENT', 10, NULL, 0, 1
) seed_row
LEFT JOIN vouchers prev ON prev.code=seed_row.code
WHERE prev.id IS NULL;

-- Skip SHOP10 when no active shop has sellable stock. Re-run after adding stock.
INSERT INTO vouchers
(shop_id, code, name, voucher_type, discount_type, discount_value, min_order_value,
 per_user_limit, start_at, end_at, status)
SELECT @voucher_shop, 'SHOP10', 'Giảm 10% tại cửa hàng', 'SHOP', 'PERCENT', 10, 0,
       1, @voucher_now - INTERVAL 1 DAY, @voucher_now + INTERVAL 30 DAY, 'ACTIVE'
FROM (SELECT 'SHOP10' AS code) seed_row
LEFT JOIN vouchers prev ON prev.code=seed_row.code
WHERE @voucher_shop IS NOT NULL AND prev.id IS NULL;
