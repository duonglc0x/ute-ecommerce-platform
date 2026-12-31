-- Development only. Run after seed.sql on a fresh schema, or after 003 on an existing demo.
-- Requires the original development customer and admin. Never reassign roles on existing accounts.
USE utecommerce;
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET time_zone = '+00:00';

DELIMITER $$
CREATE PROCEDURE load_ute_operations_demo_v1()
demo: BEGIN
    DECLARE buyer, collector, store_id, category_key, purchase_id, parcel_id, seller_id BIGINT;
    DECLARE demo_hash VARCHAR(255) DEFAULT '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.';
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;
    START TRANSACTION;
    IF EXISTS (SELECT 1 FROM orders WHERE order_code = 'UTE-OPS-DEMO-001') THEN
        COMMIT;
        LEAVE demo;
    END IF;
    SET buyer = (SELECT id FROM users WHERE email = 'customer@utecommerce.local');
    SET collector = (SELECT id FROM users WHERE email = 'admin@utecommerce.local');
    IF buyer IS NULL OR collector IS NULL OR
       (SELECT COUNT(*) FROM roles WHERE name IN ('CUSTOMER','SELLER','MANAGER')) <> 3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing demo accounts or roles. Check seed.sql and migration 003.';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM users WHERE email = 'manager@utecommerce.local') THEN
        INSERT INTO users(email,password_hash,full_name,status,email_verified)
        VALUES ('manager@utecommerce.local',demo_hash,'Quản lý vận hành UTECommerce','ACTIVE',TRUE);
        INSERT INTO user_roles(user_id,role_id) SELECT LAST_INSERT_ID(),id FROM roles WHERE name='MANAGER';
    END IF;

    INSERT INTO users(email,password_hash,full_name,status,email_verified) VALUES
        ('studio@utecommerce.local', demo_hash, 'Trần Thanh Hà', 'ACTIVE', TRUE),
        ('paper@utecommerce.local', demo_hash, 'Phạm Thảo Vy', 'ACTIVE', TRUE),
        ('craft@utecommerce.local', demo_hash, 'Lê Minh Sơn', 'ACTIVE', TRUE),
        ('garden@utecommerce.local', demo_hash, 'Vũ Thiên An', 'ACTIVE', TRUE),
        ('wood@utecommerce.local', demo_hash, 'Nguyễn Ngọc Quỳnh', 'ACTIVE', TRUE);
    INSERT INTO user_roles(user_id,role_id)
    SELECT u.id,r.id FROM users u JOIN roles r
        ON r.name='CUSTOMER' OR (r.name='SELLER' AND u.email IN ('studio@utecommerce.local','wood@utecommerce.local'))
    WHERE u.email IN ('studio@utecommerce.local','paper@utecommerce.local','craft@utecommerce.local',
                      'garden@utecommerce.local','wood@utecommerce.local');
    INSERT INTO shops(owner_id,name,slug,description,phone,address,status,rejection_reason,created_at)
    SELECT u.id,d.shop_name,d.slug,d.intro,d.phone,d.address,d.state,d.reason,UTC_TIMESTAMP(6) - INTERVAL d.days_old DAY
    FROM (
        SELECT 'studio' alias_name,'Góc Bàn Học' shop_name,'goc-ban-hoc' slug,'Văn phòng phẩm và dụng cụ ghi chép dành cho sinh viên.' intro,
               '0901000101' phone,'12 Võ Văn Ngân, TP. Hồ Chí Minh' address,'ACTIVE' state,NULL reason,30 days_old
        UNION ALL SELECT 'paper','Giấy Mộc','giay-moc','Sổ tay thủ công từ giấy tái chế.','0901000102','36 Lê Lợi, Huế','PENDING',NULL,1
        UNION ALL SELECT 'craft','Xưởng Gốm Nhỏ','xuong-gom-nho','Đồ gốm gia dụng.','0901000103','25 Trần Phú, Đà Nẵng','PENDING',NULL,2
        UNION ALL SELECT 'garden','Vườn Nhà An','vuon-nha-an','Cây xanh cho góc học tập.','0901000104','Quận 1, TP. Hồ Chí Minh','REJECTED','Vui lòng bổ sung số nhà và tên đường.',4
        UNION ALL SELECT 'wood','Đồ Gỗ Quỳnh','do-go-quynh','Phụ kiện bàn làm việc.','0901000105','9 Nguyễn Trãi, Hà Nội','SUSPENDED','Đang xác minh lại nguồn gốc sản phẩm.',20
    ) d JOIN users u ON u.email=CONCAT(d.alias_name,'@utecommerce.local');
    SELECT id,owner_id INTO store_id,seller_id FROM shops WHERE slug='goc-ban-hoc';
    INSERT INTO categories(name,slug) VALUES ('Góc học tập','ute-ops-goc-hoc-tap');
    SET category_key=LAST_INSERT_ID();
    INSERT INTO products(shop_id,category_id,name,slug,description,status,approval_status,rejection_reason) VALUES
        (store_id,category_key,'Sổ tay kẻ chấm A5','ute-ops-so-tay-a5','Sổ bìa vải, 120 trang.','ACTIVE','APPROVED',NULL),
        (store_id,category_key,'Bút máy ngòi mảnh','ute-ops-but-may','Ngòi 0,5 mm, kèm ống mực.','ACTIVE','PENDING',NULL),
        (store_id,category_key,'Túi đựng bút','ute-ops-tui-but','Túi khóa kéo.','ACTIVE','REJECTED','Bổ sung kích thước và chất liệu.');
    INSERT INTO product_variants(product_id,sku,name,price,stock_quantity)
    SELECT p.id,d.sku,d.label,d.price,d.stock FROM products p JOIN (
        SELECT 'ute-ops-so-tay-a5' slug,'UTE-OPS-A5-XANH' sku,'Xanh' label,45000 price,19 stock
        UNION ALL SELECT 'ute-ops-so-tay-a5','UTE-OPS-A5-KEM','Kem',45000,19
        UNION ALL SELECT 'ute-ops-but-may','UTE-OPS-BUT','Đen',85000,12
        UNION ALL SELECT 'ute-ops-tui-but','UTE-OPS-TUI','Nâu',65000,10
    ) d ON d.slug=p.slug WHERE p.shop_id=store_id;
    INSERT INTO inventory_transactions(variant_id,created_by,transaction_type,quantity_delta,stock_before,stock_after)
    SELECT v.id,seller_id,'INITIAL',v.stock_quantity+(p.approval_status='APPROVED'),0,v.stock_quantity+(p.approval_status='APPROVED')
    FROM product_variants v JOIN products p ON p.id=v.product_id WHERE p.shop_id=store_id;

    INSERT INTO orders(order_code,user_id,receiver_name,receiver_phone,province,ward,address_detail,
                       subtotal,total_amount,payment_method,payment_status)
    VALUES ('UTE-OPS-DEMO-001',buyer,'Khách hàng UTECommerce','0901000111','TP. Hồ Chí Minh','Linh Chiểu',
            '1 Võ Văn Ngân',90000,90000,'COD','SUCCESS');
    SET purchase_id=LAST_INSERT_ID();
    INSERT INTO shop_orders(shop_order_code,order_id,shop_id,subtotal,total_amount,seller_revenue,status)
    VALUES ('SHP-OPS-DEMO-001',purchase_id,store_id,90000,90000,90000,'COMPLETED');
    SET parcel_id=LAST_INSERT_ID();
    INSERT INTO order_items(shop_order_id,variant_id,product_name,variant_name,sku,unit_price,quantity,total_price)
    SELECT parcel_id,v.id,p.name,v.name,v.sku,v.price,1,v.price FROM product_variants v
    JOIN products p ON p.id=v.product_id WHERE p.shop_id=store_id AND p.approval_status='APPROVED';
    INSERT INTO order_status_history(shop_order_id,changed_by,new_status) VALUES (parcel_id,collector,'COMPLETED');
    INSERT INTO payments(order_id,transaction_code,method,amount,status,paid_at)
    VALUES (purchase_id,'PAY-OPS-DEMO-001','COD',90000,'SUCCESS',UTC_TIMESTAMP(6));
    INSERT INTO cod_receipts(payment_id,shop_order_id,collected_by,amount,collected_at)
    VALUES (LAST_INSERT_ID(),parcel_id,collector,90000,UTC_TIMESTAMP(6));
    INSERT INTO inventory_transactions(variant_id,order_item_id,created_by,transaction_type,quantity_delta,stock_before,stock_after)
    SELECT variant_id,id,buyer,'SALE',-1,20,19 FROM order_items WHERE shop_order_id=parcel_id;
    INSERT INTO reviews(order_item_id,user_id,rating,comment,status)
    SELECT id,buyer,IF(sku='UTE-OPS-A5-XANH',5,3),IF(sku='UTE-OPS-A5-XANH','Giấy dày, mực không lem.','Bìa hơi mỏng.'),
           IF(sku='UTE-OPS-A5-XANH','VISIBLE','HIDDEN')
    FROM order_items WHERE shop_order_id=parcel_id;
    COMMIT;
END$$
DELIMITER ;
CALL load_ute_operations_demo_v1();
DROP PROCEDURE load_ute_operations_demo_v1;
