-- MySQL 8. Test fixtures only. Read docs/order-seed.md first.
-- Requires seed.sql, seed-demo.sql, seed-shipping-providers.sql in an isolated test copy.
-- Use a fresh connection. Explicitly opt in with SET @ute_demo_shipping = 'TEST_ONLY';
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;

DELIMITER $$
CREATE PROCEDURE load_ute_test_shipping_v1()
SQL SECURITY INVOKER
demo: BEGIN
    DECLARE buyer_id, manager_id, store_a, store_b, carrier_id, sku_a, sku_b, locked_id BIGINT;
    DECLARE t DATETIME(6) DEFAULT UTC_TIMESTAMP(6) + INTERVAL 7 HOUR;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF NOT (CAST(@ute_demo_shipping AS BINARY) <=> 'TEST_ONLY') THEN
        SELECT 'Skipped. Test fixtures require explicit opt-in. See docs/order-seed.md.' AS result;
        LEAVE demo;
    END IF;
    SET @ute_demo_shipping = NULL;
    SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
    START TRANSACTION;
    IF EXISTS (SELECT 1 FROM orders WHERE order_code='UTE-D2-PENDING') THEN
        ROLLBACK;
        SELECT 'UTE-D2-PENDING already exists. No changes.' AS result;
        LEAVE demo;
    END IF;

    SELECT MAX(IF(u.email='customer@utecommerce.local' AND r.name='CUSTOMER',u.id,NULL)),
           MAX(IF(u.email='manager@utecommerce.local' AND r.name='MANAGER',u.id,NULL)),
           MAX(IF(u.email='seller@utecommerce.local' AND r.name='SELLER'
                  AND s.slug='utecommerce-default-shop' AND s.status='ACTIVE',s.id,NULL)),
           MAX(IF(u.email='moc@utecommerce.local' AND r.name='SELLER'
                  AND s.slug='demo-moc' AND s.status='ACTIVE',s.id,NULL))
    INTO buyer_id, manager_id, store_a, store_b
    FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
    LEFT JOIN shops s ON s.owner_id=u.id
    WHERE u.status='ACTIVE' AND u.email_verified=1;

    SET carrier_id = (SELECT id FROM shipping_providers WHERE code='UTE_EXPRESS' AND status='ACTIVE');
    SET sku_a = (SELECT id FROM product_variants WHERE sku='DEMO-PODS');
    SET sku_b = (SELECT id FROM product_variants WHERE sku='DEMO-LAMP');
    IF buyer_id IS NULL OR manager_id IS NULL OR store_a IS NULL OR store_b IS NULL
       OR carrier_id IS NULL OR sku_a IS NULL OR sku_b IS NULL
       OR NOT EXISTS (SELECT 1 FROM orders WHERE order_code='UTE-DEMO-001' AND user_id=buyer_id) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Check demo accounts, shops, SKUs and UTE_EXPRESS. See docs/order-seed.md.';
    END IF;

    -- Lock in application order, before taking price and stock snapshots.
    SELECT id INTO locked_id FROM product_variants WHERE id=LEAST(sku_a,sku_b) FOR UPDATE;
    SELECT id INTO locked_id FROM product_variants WHERE id=GREATEST(sku_a,sku_b) FOR UPDATE;
    IF EXISTS (SELECT 1 FROM inventory_transactions
               WHERE variant_id IN (sku_a,sku_b) AND created_at>=t-INTERVAL 60 MINUTE) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Recent inventory activity. Use a clean test copy to keep stock history chronological.';
    END IF;

    -- One item per parcel. MULTI has a paid COD parcel A and an independent pending parcel B.
    CREATE TEMPORARY TABLE d2_plan (
        ref VARCHAR(16), sku_id BIGINT, phase VARCHAR(20), transit VARCHAR(30), minutes_ago INT,
        PRIMARY KEY(ref,sku_id)
    ) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
    INSERT INTO d2_plan VALUES
        ('COMPLETE',sku_a,'COMPLETED','DELIVERED',60),
        ('MULTI',   sku_a,'DELIVERED','DELIVERED',55),
        ('MULTI',   sku_b,'PENDING',NULL,55),
        ('DELIVER', sku_a,'DELIVERED','DELIVERED',50),
        ('FAILED',  sku_a,'SHIPPING','FAILED',45),
        ('TRANSIT', sku_a,'SHIPPING','IN_TRANSIT',40),
        ('PREPARE', sku_a,'PROCESSING',NULL,35),
        ('REQUEST', sku_a,'CONFIRMED',NULL,30),
        ('CANCEL',  sku_b,'CANCELLED',NULL,25),
        ('QR',      sku_a,'PENDING',NULL,20),
        ('PENDING', sku_a,'PENDING',NULL,15);

    -- At the original demo prices, the 10% platform discount splits exactly after the shop discount.
    CREATE TEMPORARY TABLE d2_lines AS
    SELECT d.ref, d.phase, d.transit, t - INTERVAL d.minutes_ago MINUTE AS placed,
           CONCAT('SHP-D2-',d.ref,IF(p.shop_id=store_a,'-A','-B')) AS parcel_code,
           p.shop_id, v.id AS variant_id, v.price, IF(p.shop_id=store_b,10000,0) AS shop_cut,
           IF(d.ref IN ('MULTI','CANCEL'),(v.price-IF(p.shop_id=store_b,10000,0))/10,0) AS platform_cut,
           30000 AS fee, v.stock_quantity AS opening_stock, v.reserved_quantity AS reserved_stock
    FROM d2_plan d JOIN product_variants v ON v.id=d.sku_id
    JOIN products p ON p.id=v.product_id
    WHERE v.status='ACTIVE' AND p.status='ACTIVE' AND p.approval_status='APPROVED' AND p.deleted_at IS NULL
      AND ((v.sku='DEMO-PODS' AND p.shop_id=store_a AND v.price=2390000)
        OR (v.sku='DEMO-LAMP' AND p.shop_id=store_b AND v.price=259000));

    IF (SELECT COUNT(*) FROM d2_lines) <> 11 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected original active demo SKUs with unchanged prices.';
    END IF;
    IF EXISTS (
        SELECT variant_id FROM d2_lines GROUP BY variant_id
        HAVING MIN(opening_stock-reserved_stock)<COUNT(*)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Insufficient demo stock for the fixture orders.';
    END IF;

    INSERT INTO orders(order_code,user_id,receiver_name,receiver_phone,province,ward,address_detail,
                       subtotal,shipping_fee,discount_amount,total_amount,payment_method,payment_status,created_at,updated_at)
    SELECT CONCAT('UTE-D2-',ref),buyer_id,'Trần Minh An','0900000001','TP. Hồ Chí Minh','Phường Thủ Đức',
           'Phòng A101, khu nhà mẫu UTE',SUM(price),SUM(fee),SUM(shop_cut+platform_cut),
           SUM(price+fee-shop_cut-platform_cut),IF(ref='QR','VIETQR','COD'),
           CASE WHEN ref IN ('COMPLETE','QR') THEN 'SUCCESS' WHEN ref='CANCEL' THEN 'CANCELLED' ELSE 'PENDING' END,
           placed,placed + INTERVAL CASE ref WHEN 'COMPLETE' THEN 11 WHEN 'QR' THEN 1 WHEN 'CANCEL' THEN 1 ELSE 0 END MINUTE
    FROM d2_lines GROUP BY ref,placed ORDER BY placed;

    INSERT INTO shop_orders(shop_order_code,order_id,shop_id,subtotal,shipping_fee,shop_discount,platform_discount,
                            total_amount,seller_revenue,status,created_at,updated_at)
    SELECT d.parcel_code,o.id,d.shop_id,d.price,d.fee,d.shop_cut,d.platform_cut,
           d.price+d.fee-d.shop_cut-d.platform_cut,d.price-d.shop_cut,d.phase,d.placed,
           d.placed + INTERVAL CASE d.phase WHEN 'CONFIRMED' THEN 2 WHEN 'PROCESSING' THEN 4 WHEN 'SHIPPING' THEN 6
               WHEN 'DELIVERED' THEN 10 WHEN 'COMPLETED' THEN 12 WHEN 'CANCELLED' THEN 1 ELSE 0 END MINUTE
    FROM d2_lines d JOIN orders o ON o.order_code=CONCAT('UTE-D2-',d.ref);

    INSERT INTO order_items(shop_order_id,variant_id,product_name,variant_name,sku,image_url,unit_price,quantity,total_price)
    SELECT so.id,v.id,p.name,v.name,v.sku,COALESCE(v.image_url,i.image_url),d.price,1,d.price
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code
    JOIN product_variants v ON v.id=d.variant_id JOIN products p ON p.id=v.product_id
    LEFT JOIN product_images i ON i.product_id=p.id AND i.is_primary=1;

    -- Avoid consuming existing demonstration vouchers or real customer quotas.
    INSERT INTO vouchers(shop_id,code,name,voucher_type,discount_type,discount_value,per_user_limit,start_at,end_at)
    VALUES (store_b,'D2SHOP','Thử hủy đơn shop','SHOP','FIXED',10000,2,UTC_TIMESTAMP()-INTERVAL 1 DAY,UTC_TIMESTAMP()+INTERVAL 30 DAY),
           (NULL,'D2UTE','Thử hủy đơn nhiều shop','PLATFORM','PERCENT',10,2,UTC_TIMESTAMP()-INTERVAL 1 DAY,UTC_TIMESTAMP()+INTERVAL 30 DAY);
    INSERT INTO voucher_usages(voucher_id,user_id,order_id,shop_order_id,discount_amount,status,used_at)
    SELECT v.id,buyer_id,so.order_id,IF(v.shop_id IS NULL,NULL,so.id),
           SUM(IF(v.shop_id IS NULL,d.platform_cut,d.shop_cut)),IF(d.ref='CANCEL','RELEASED','APPLIED'),d.placed-INTERVAL 7 HOUR
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code
    JOIN vouchers v ON (v.code='D2SHOP' AND d.shop_cut>0) OR (v.code='D2UTE' AND d.platform_cut>0)
    GROUP BY v.id,so.order_id,IF(v.shop_id IS NULL,NULL,so.id),d.ref,d.placed;

    INSERT INTO order_status_history(shop_order_id,changed_by,old_status,new_status,note,created_at)
    SELECT so.id,CASE WHEN h.phase IN ('PENDING','CANCELLED','COMPLETED') THEN buyer_id
                      WHEN h.phase='DELIVERED' THEN manager_id ELSE sh.owner_id END,
           h.prev,h.phase,h.note,d.placed + INTERVAL h.mins MINUTE
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code JOIN shops sh ON sh.id=d.shop_id
    JOIN (
        SELECT NULL AS prev,'PENDING' AS phase,0 AS mins,'Khách hàng đặt hàng thành công' AS note
        UNION ALL SELECT 'PENDING','CONFIRMED',2,'Cửa hàng xác nhận đơn'
        UNION ALL SELECT 'CONFIRMED','PROCESSING',4,'Cửa hàng chuẩn bị hàng'
        UNION ALL SELECT 'PROCESSING','SHIPPING',6,'Đã bàn giao cho UTE Express'
        UNION ALL SELECT 'SHIPPING','DELIVERED',10,'Giao thành công'
        UNION ALL SELECT 'DELIVERED','COMPLETED',12,'Khách đã nhận đủ hàng'
        UNION ALL SELECT 'PENDING','CANCELLED',1,'Đặt nhầm sản phẩm'
    ) h ON d.placed + INTERVAL h.mins MINUTE <= so.updated_at
        AND (h.phase<>'CANCELLED' OR d.phase='CANCELLED')
    ORDER BY d.placed,h.mins;

    INSERT INTO order_cancel_requests(shop_order_id,requested_by,reason,status,created_at)
    SELECT so.id,buyer_id,'Muốn thay đổi địa chỉ','PENDING',d.placed+INTERVAL 3 MINUTE
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code WHERE d.ref='REQUEST';

    INSERT INTO shipments(shop_order_id,provider_id,tracking_number,status,shipping_fee,shipped_at,delivered_at,created_at,updated_at)
    SELECT so.id,carrier_id,CONCAT('UTEX-TEST-',d.ref),d.transit,d.fee,d.placed+INTERVAL 6 MINUTE,
           IF(d.transit='DELIVERED',d.placed+INTERVAL 10 MINUTE,NULL),d.placed+INTERVAL 6 MINUTE,
           d.placed+INTERVAL IF(d.transit='IN_TRANSIT',6,10) MINUTE
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code WHERE d.transit IS NOT NULL;

    INSERT INTO shipment_tracking(shipment_id,status,location,description,event_at,created_at)
    SELECT s.id,h.phase,h.place,h.note,d.placed+INTERVAL h.mins MINUTE,d.placed+INTERVAL h.mins MINUTE
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code JOIN shipments s ON s.shop_order_id=so.id
    JOIN (
        SELECT 'IN_TRANSIT' AS phase,6 AS mins,'Kho UTE' AS place,'Nhận kiện từ cửa hàng' AS note
        UNION ALL SELECT 'OUT_FOR_DELIVERY',8,'Thủ Đức','Đang giao đến khách'
        UNION ALL SELECT 'DELIVERED',10,'Thủ Đức','Đã giao hàng'
        UNION ALL SELECT 'FAILED',10,'Thủ Đức','Khách hẹn giao lại'
    ) h ON h.phase=d.transit OR h.phase='IN_TRANSIT' OR (h.phase='OUT_FOR_DELIVERY' AND d.transit<>'IN_TRANSIT')
    ORDER BY d.placed,h.mins;

    -- Paid QR is intentionally a test provider with no bank reference, checkout URL or Casso event.
    INSERT INTO payments(order_id,transaction_code,provider,method,amount,status,paid_at,created_at,updated_at)
    SELECT o.id,CONCAT('TEST-PAY-',o.order_code),IF(o.payment_method='VIETQR','TEST','INTERNAL'),o.payment_method,
           IF(o.payment_status='CANCELLED',0,o.total_amount),o.payment_status,
           IF(o.payment_status='SUCCESS',o.updated_at-INTERVAL 7 HOUR,NULL),o.created_at,o.updated_at
    FROM orders o JOIN (SELECT DISTINCT ref FROM d2_lines) d ON o.order_code=CONCAT('UTE-D2-',d.ref);
    INSERT INTO payment_sessions(payment_id,session_code,status,expires_at,created_at)
    SELECT p.id,p.transaction_code,'SUCCESS',p.created_at-INTERVAL 7 HOUR+INTERVAL 15 MINUTE,p.created_at
    FROM payments p WHERE p.transaction_code='TEST-PAY-UTE-D2-QR';
    INSERT INTO cod_receipts(payment_id,shop_order_id,collected_by,amount,collected_at)
    SELECT p.id,so.id,manager_id,so.total_amount,d.placed+INTERVAL 11 MINUTE-INTERVAL 7 HOUR
    FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code JOIN payments p ON p.order_id=so.order_id
    WHERE d.ref IN ('COMPLETE','MULTI') AND d.transit='DELIVERED';

    -- Each sale or restoration updates one SKU version. Keep the original order item as the link.
    INSERT INTO inventory_transactions(variant_id,order_item_id,created_by,transaction_type,quantity_delta,
                                       stock_before,stock_after,note,created_at)
    SELECT variant_id,line_id,buyer_id,kind,qty_delta,balance-qty_delta,balance,note,occurred
    FROM (
        SELECT d.variant_id,oi.id AS line_id,m.kind,m.qty_delta,m.note,d.placed+INTERVAL m.mins MINUTE AS occurred,
               d.opening_stock + SUM(m.qty_delta) OVER (PARTITION BY d.variant_id ORDER BY d.placed,m.mins) AS balance
        FROM d2_lines d JOIN shop_orders so ON so.shop_order_code=d.parcel_code JOIN order_items oi ON oi.shop_order_id=so.id
        JOIN (
            SELECT 'SALE' AS kind,-1 AS qty_delta,0 AS mins,'Đơn thử nghiệm' AS note
            UNION ALL SELECT 'ORDER_CANCELLED',1,1,'Đặt nhầm sản phẩm'
        ) m ON m.kind='SALE' OR d.phase='CANCELLED'
    ) movements ORDER BY occurred,line_id;
    UPDATE product_variants v JOIN (
        SELECT variant_id,SUM(phase<>'CANCELLED') AS sold,COUNT(*)+SUM(phase='CANCELLED') AS revisions
        FROM d2_lines GROUP BY variant_id
    ) b ON b.variant_id=v.id
    SET v.stock_quantity=v.stock_quantity-b.sold,v.version=v.version+b.revisions;

    DROP TEMPORARY TABLE d2_plan,d2_lines;
    COMMIT;
    SELECT 'Loaded 10 UTE-D2 test orders, 11 parcels and 5 shipments.' AS result;
END$$
DELIMITER ;

CALL load_ute_test_shipping_v1();
DROP PROCEDURE load_ute_test_shipping_v1;
