-- MySQL 8, local development only. Run in a NEW connection after seed.sql.
-- The temporary loader wraps all inserts in one transaction. Never run on production.
-- Demo product photography: https://dummyjson.com/docs/products (external HTTPS links).
USE utecommerce;
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET time_zone = '+00:00';

DELIMITER $$
CREATE PROCEDURE load_ute_demo_v1()
SQL SECURITY INVOKER
demo: BEGIN
    DECLARE t DATETIME(6) DEFAULT UTC_TIMESTAMP(6);
    DECLARE buyer, other_buyer, collector, tech, home, fashion, basket BIGINT;
    DECLARE demo_hash VARCHAR(255) DEFAULT '$2a$10$Sg/LEi.AHmI2HkkToy7rfezVWglgrzKGcossDeJ2D5ksm3kqppPu.';
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    -- Use an immutable order code as the marker. Preserve subsequent edits, sales and reads.
    IF EXISTS (SELECT 1 FROM orders WHERE order_code='UTE-DEMO-001') THEN
        ROLLBACK;
        SELECT 'UTE-DEMO-001 already exists. No changes.' AS result;
        LEAVE demo;
    END IF;

    SELECT MAX(IF(u.email='customer@utecommerce.local' AND r.name='CUSTOMER',u.id,NULL)),
           MAX(IF(u.email='admin@utecommerce.local' AND r.name='ADMIN',u.id,NULL)),
           MAX(IF(u.email='seller@utecommerce.local' AND r.name='SELLER'
                  AND s.slug='utecommerce-default-shop' AND s.status='ACTIVE',s.id,NULL))
    INTO buyer, collector, tech
    FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
    LEFT JOIN shops s ON s.owner_id=u.id
    WHERE u.status='ACTIVE' AND u.email_verified=1;
    IF buyer IS NULL OR collector IS NULL OR tech IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected active local accounts and default shop from seed.sql';
    END IF;

    -- Same initial development password as seed.sql. Never copy a live user's password hash.
    INSERT INTO users(email,password_hash,full_name,status,email_verified,created_at) VALUES
        ('moc@utecommerce.local',demo_hash,'Mộc Gia Dụng','ACTIVE',1,t - INTERVAL 60 DAY),
        ('may@utecommerce.local',demo_hash,'Mây Studio','ACTIVE',1,t - INTERVAL 60 DAY),
        ('linh@utecommerce.local',demo_hash,'Nguyễn Khánh Linh','ACTIVE',1,t - INTERVAL 45 DAY);
    INSERT INTO user_roles(user_id,role_id)
    SELECT u.id,r.id FROM users u JOIN roles r ON r.name=IF(u.email='linh@utecommerce.local','CUSTOMER','SELLER')
    WHERE u.email IN ('moc@utecommerce.local','may@utecommerce.local','linh@utecommerce.local');
    SELECT id INTO other_buyer FROM users WHERE email='linh@utecommerce.local';

    INSERT INTO shops(owner_id,name,slug,description,status,created_at)
    SELECT id,full_name,IF(email='moc@utecommerce.local','demo-moc','demo-may'),
           IF(email='moc@utecommerce.local','Đồ gia dụng cho căn bếp và góc làm việc.',
              'Trang phục, giày và túi cho những ngày đến trường.'),'ACTIVE',t - INTERVAL 59 DAY
    FROM users WHERE email IN ('moc@utecommerce.local','may@utecommerce.local');
    SELECT id INTO home FROM shops WHERE slug='demo-moc';
    SELECT id INTO fashion FROM shops WHERE slug='demo-may';

    INSERT INTO categories(name,slug) VALUES
        ('Điện thoại','demo-phone'),('Laptop','demo-laptop'),('Máy tính bảng','demo-tablet'),
        ('Âm thanh','demo-audio'),('Phụ kiện','demo-accessory'),('Đồng hồ','demo-watch'),
        ('Thời trang','demo-fashion'),('Nhà cửa và gia dụng','demo-home');
    INSERT INTO categories(parent_id,name,slug)
    SELECT c.id,d.label,d.slug FROM (
        SELECT 'demo-fashion' AS parent,'Áo sơ mi' AS label,'demo-shirt' AS slug
        UNION ALL SELECT 'demo-fashion','Giày thể thao','demo-shoes'
        UNION ALL SELECT 'demo-fashion','Túi và balô','demo-bag'
        UNION ALL SELECT 'demo-home','Trang trí nhà cửa','demo-decor'
        UNION ALL SELECT 'demo-home','Dụng cụ bếp','demo-kitchen'
    ) d JOIN categories c ON c.slug=d.parent;

    INSERT INTO brands(name,slug) VALUES
        ('Apple','demo-apple'),('OPPO','demo-oppo'),('realme','demo-realme'),('ASUS','demo-asus'),
        ('Dell','demo-dell'),('Samsung','demo-samsung'),('Beats','demo-beats'),('Nike','demo-nike'),
        ('PUMA','demo-puma'),('Mộc','demo-moc'),('Mây','demo-may');
    INSERT INTO attributes(name,code) VALUES
        ('Dung lượng','DEMO_STORAGE'),('Cỡ áo','DEMO_SIZE'),('Cỡ giày','DEMO_SHOE');

    -- Each entry describes one product. Short codes only identify rows inside this seed.
    CREATE TEMPORARY TABLE demo_catalog (
        code VARCHAR(20) PRIMARY KEY, shop BIGINT, category VARCHAR(20), brand VARCHAR(20),
        title VARCHAR(255), summary VARCHAR(500), spec VARCHAR(80), detail VARCHAR(100),
        photo VARCHAR(150), photos INT, grams INT, priority_no INT UNIQUE
    );
    INSERT INTO demo_catalog VALUES
    ('ip13',tech,'phone','apple','iPhone 13 Pro','Cụm ba camera và màn hình mượt, phù hợp quay video khi di chuyển.','Màn hình','OLED 6,1 inch','smartphones/iphone-13-pro',2,204,1),
    ('puma',fashion,'shoes','puma','Giày PUMA Future Rider','Giày thể thao phối màu với đế êm, dễ phối cùng quần jeans.','Kiểu buộc','Dây buộc','mens-shoes/puma-future-rider-trainers',2,690,2),
    ('lamp',home,'decor','moc','Đèn bàn Mộc An','Ánh sáng dịu cho góc đọc sách nhỏ cạnh giường hoặc bàn học.','Nguồn điện','220 V','home-decoration/table-lamp',1,750,3),
    ('max',tech,'audio','apple','Tai nghe AirPods Max bạc','Đệm tai ôm kín và chế độ chống ồn cho lúc học tập, làm việc.','Kết nối','Bluetooth','mobile-accessories/apple-airpods-max-silver',1,385,4),
    ('bag',fashion,'bag','may','Balô Mây màu kem','Ngăn chính rộng, dây đeo điều chỉnh được và bề mặt dễ lau.','Chất liệu','Da tổng hợp','womens-bags/white-faux-leather-backpack',2,530,5),
    ('mac14',tech,'laptop','apple','MacBook Pro 14 inch xám','Laptop vỏ nhôm gọn nhẹ cho thiết kế, lập trình và dựng video.','Màn hình','14 inch','laptops/apple-macbook-pro-14-inch-space-grey',2,1600,6),
    ('blend',home,'kitchen','moc','Máy xay sinh tố Mộc Fresh','Cối tháo rời để vệ sinh sau khi xay trái cây hoặc pha sinh tố.','Dung tích','1,5 lít','kitchen-accessories/boxed-blender',2,2100,7),
    ('mini',tech,'tablet','apple','iPad mini 2021 Starlight','Máy tính bảng nhỏ gọn để đọc tài liệu và ghi chú trên lớp.','Màn hình','8,3 inch','tablets/ipad-mini-2021-starlight',2,293,8),
    ('pods',tech,'audio','apple','Tai nghe Bluetooth Apple AirPods','Tai nghe không dây kèm hộp sạc nhỏ gọn, dễ mang theo.','Kiểu tai nghe','Earbuds','mobile-accessories/apple-airpods',2,55,9),
    ('shirt',fashion,'shirt','may','Áo sơ mi Mây kẻ xanh đen','Phom suông vừa, có thể mặc riêng hoặc khoác ngoài áo thun.','Chất liệu','Cotton pha','mens-shirts/blue-&-black-check-shirt',2,240,10),
    ('pot',home,'decor','moc','Chậu cây để bàn Mộc Xanh','Chậu trang trí nhỏ cho bệ cửa sổ và kệ sách.','Vị trí','Trong nhà','home-decoration/plant-pot',2,450,11),
    ('watch',tech,'watch','apple','Apple Watch Series 4 Gold','Theo dõi vận động và nhận thông báo ngay trên cổ tay.','Kết nối','GPS, Bluetooth','mobile-accessories/apple-watch-series-4-gold',2,45,12),
    ('oppo',tech,'phone','oppo','Điện thoại OPPO A57','Màn hình rộng và pin dung lượng lớn cho các tác vụ hằng ngày.','Pin','5.000 mAh','smartphones/oppo-a57',2,187,13),
    ('flex',tech,'audio','beats','Tai nghe thể thao Beats Flex','Dây đeo cổ mềm, hai đầu tai nghe có nam châm giữ gọn khi tháo.','Kết nối','Bluetooth','mobile-accessories/beats-flex-wireless-earphones',1,19,14),
    ('lunch',home,'kitchen','moc','Hộp cơm Mộc Lunch','Hộp đựng cơm có nắp đậy, tiện mang bữa trưa đến trường.','Dung tích','900 ml','kitchen-accessories/lunch-box',1,310,15),
    ('air',fashion,'shoes','nike','Giày Nike Air Jordan 1 đỏ đen','Giày cổ cao với các mảng màu tương phản và đế cao su.','Kiểu dáng','Cổ cao','mens-shoes/nike-air-jordan-1-red-and-black',2,850,16),
    ('dell',tech,'laptop','dell','Laptop Dell XPS 13 9300','Thiết kế viền mỏng, vừa túi đựng laptop khi di chuyển.','Màn hình','13,4 inch','laptops/new-dell-xps-13-9300-laptop',2,1270,17),
    ('mag',tech,'accessory','apple','Pin dự phòng MagSafe Battery Pack','Gắn trực tiếp vào mặt lưng iPhone tương thích MagSafe.','Sạc','Không dây','mobile-accessories/apple-magsafe-battery-pack',2,114,18),
    ('oven',home,'kitchen','moc','Lò vi sóng Mộc Compact','Hâm nóng và rã đông thức ăn cho căn bếp nhỏ.','Dung tích','20 lít','kitchen-accessories/microwave-oven',2,10500,19),
    ('tab',tech,'tablet','samsung','Galaxy Tab S8 Plus xám','Không gian hiển thị rộng cho học trực tuyến và chia đôi màn hình.','Màn hình','12,4 inch','tablets/samsung-galaxy-tab-s8-plus-grey',2,567,20),
    ('real',tech,'phone','realme','Điện thoại realme C35','Thân máy mỏng, màn hình lớn để xem phim và đọc tin tức.','Màn hình','6,6 inch','smartphones/realme-c35',2,189,21),
    ('plaid',fashion,'shirt','may','Áo sơ mi Mây kẻ ô','Áo dài tay kẻ ô với cổ bẻ, dễ phối cùng quần vải.','Kiểu dáng','Dài tay','mens-shirts/man-plaid-shirt',2,260,22),
    ('zen',tech,'laptop','asus','ASUS Zenbook Pro Duo','Hai màn hình giúp theo dõi tài liệu và công cụ chỉnh sửa song song.','Thiết kế','Màn hình kép','laptops/asus-zenbook-pro-dual-screen-laptop',2,2400,23),
    ('pod',tech,'audio','apple','Loa HomePod mini xám','Loa để bàn nhỏ gọn cho phòng ngủ hoặc góc làm việc.','Kết nối','Wi-Fi, Bluetooth','mobile-accessories/apple-homepod-mini-cosmic-grey',1,345,24),
    ('case12',tech,'accessory','apple','Ốp lưng MagSafe iPhone 12 màu mận','Ốp silicone mềm ôm sát thân máy, hỗ trợ sạc MagSafe.','Chất liệu','Silicone','mobile-accessories/iphone-12-silicone-case-with-magsafe-plum',2,48,25);

    INSERT INTO products(shop_id,category_id,brand_id,name,slug,short_description,description,
                         status,approval_status,created_at,updated_at)
    SELECT d.shop,c.id,b.id,d.title,CONCAT('demo-',d.code),d.summary,
           CONCAT(d.summary,CHAR(10),d.spec,': ',d.detail,'.'),'ACTIVE',
           IF(d.code='case12','PENDING','APPROVED'),
           t - INTERVAL 32 DAY - INTERVAL d.priority_no HOUR,t - INTERVAL 31 DAY
    FROM demo_catalog d JOIN categories c ON c.slug=CONCAT('demo-',d.category)
    JOIN brands b ON b.slug=CONCAT('demo-',d.brand) ORDER BY d.priority_no;
    IF ROW_COUNT() <> 25 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Incomplete demo catalog';
    END IF;

    INSERT INTO product_images(product_id,image_url,public_id,is_primary,sort_order)
    SELECT p.id,CONCAT('https://cdn.dummyjson.com/product-images/',d.photo,'/',n.i,'.webp'),
           CONCAT('external:demo-',d.code,'-',n.i),n.i=1,n.i-1
    FROM demo_catalog d JOIN products p ON p.slug=CONCAT('demo-',d.code)
    JOIN (SELECT 1 AS i UNION ALL SELECT 2) n ON n.i<=d.photos;
    INSERT INTO product_specifications(product_id,name,value)
    SELECT p.id,d.spec,d.detail FROM demo_catalog d JOIN products p ON p.slug=CONCAT('demo-',d.code);

    CREATE TEMPORARY TABLE demo_skus (
        code VARCHAR(20), item VARCHAR(32) PRIMARY KEY, option_code VARCHAR(20), label VARCHAR(50),
        price INT, list_price INT, opening INT
    );
    INSERT INTO demo_skus VALUES
    ('ip13','IP13-128','STORAGE','128 GB',12990000,15990000,18),
    ('ip13','IP13-256','STORAGE','256 GB',14990000,17990000,12),
    ('ip13','IP13-512','STORAGE','512 GB',16990000,NULL,0),
    ('puma','PUMA-39','SHOE','39',1390000,1890000,5),
    ('puma','PUMA-40','SHOE','40',1390000,1890000,8),
    ('puma','PUMA-41','SHOE','41',1390000,1890000,6),
    ('lamp','LAMP',NULL,NULL,259000,320000,30),
    ('max','MAX',NULL,NULL,9890000,11990000,7),
    ('bag','BAG',NULL,NULL,389000,450000,16),
    ('mac14','MAC-512','STORAGE','512 GB',31990000,36990000,6),
    ('mac14','MAC-1T','STORAGE','1 TB',36990000,NULL,3),
    ('blend','BLEND',NULL,NULL,690000,850000,12),
    ('mini','MINI-64','STORAGE','64 GB',8990000,10990000,10),
    ('mini','MINI-256','STORAGE','256 GB',11990000,NULL,4),
    ('pods','PODS',NULL,NULL,2390000,2890000,28),
    ('shirt','SHIRT-M','SIZE','M',229000,290000,10),
    ('shirt','SHIRT-L','SIZE','L',229000,290000,14),
    ('shirt','SHIRT-XL','SIZE','XL',229000,290000,3),
    ('pot','POT',NULL,NULL,89000,NULL,36),
    ('watch','WATCH',NULL,NULL,3290000,3990000,8),
    ('oppo','OPPO',NULL,NULL,3490000,NULL,10),
    ('flex','FLEX',NULL,NULL,890000,1190000,14),
    ('lunch','LUNCH',NULL,NULL,125000,NULL,25),
    ('air','AIR-40','SHOE','40',3150000,NULL,4),
    ('air','AIR-41','SHOE','41',3150000,NULL,6),
    ('dell','DELL',NULL,NULL,17990000,21990000,5),
    ('mag','MAG',NULL,NULL,1590000,NULL,13),
    ('oven','OVEN',NULL,NULL,1690000,1890000,7),
    ('tab','TAB',NULL,NULL,12490000,NULL,9),
    ('real','REAL',NULL,NULL,2990000,NULL,11),
    ('plaid','PLAID-M','SIZE','M',249000,NULL,8),
    ('plaid','PLAID-L','SIZE','L',249000,NULL,9),
    ('zen','ZEN',NULL,NULL,38990000,NULL,0),
    ('pod','POD',NULL,NULL,2290000,NULL,8),
    ('case12','CASE12',NULL,NULL,490000,NULL,10);

    INSERT INTO attribute_values(attribute_id,value)
    SELECT DISTINCT a.id,s.label FROM demo_skus s JOIN attributes a ON a.code=CONCAT('DEMO_',s.option_code);
    INSERT INTO product_variants(product_id,sku,name,price,original_price,stock_quantity,weight_gram,created_at)
    SELECT p.id,CONCAT('DEMO-',s.item),s.label,s.price,s.list_price,s.opening,d.grams,p.created_at
    FROM demo_skus s JOIN demo_catalog d ON d.code=s.code JOIN products p ON p.slug=CONCAT('demo-',s.code)
    ORDER BY d.priority_no,s.price,s.label;
    INSERT INTO variant_attribute_values(variant_id,attribute_value_id,attribute_id)
    SELECT v.id,av.id,a.id FROM demo_skus s JOIN product_variants v ON v.sku=CONCAT('DEMO-',s.item)
    JOIN attributes a ON a.code=CONCAT('DEMO_',s.option_code)
    JOIN attribute_values av ON av.attribute_id=a.id AND av.value=s.label;
    INSERT INTO inventory_transactions(variant_id,created_by,transaction_type,quantity_delta,stock_before,stock_after,created_at)
    SELECT v.id,sh.owner_id,'INITIAL',s.opening,0,s.opening,v.created_at
    FROM demo_skus s JOIN product_variants v ON v.sku=CONCAT('DEMO-',s.item)
    JOIN products p ON p.id=v.product_id JOIN shops sh ON sh.id=p.shop_id WHERE s.opening>0;


    -- Historical purchases. Prices, totals and stock movements come from the same lines.
    CREATE TEMPORARY TABLE demo_orders (
        ref CHAR(3) PRIMARY KEY, customer BIGINT, placed DATETIME(6), phase VARCHAR(20)
    );
    INSERT INTO demo_orders VALUES
        ('001',buyer,t - INTERVAL 7 DAY,'COMPLETED'),
        ('002',buyer,t - INTERVAL 14 DAY,'COMPLETED'),
        ('003',other_buyer,t - INTERVAL 16 DAY,'COMPLETED'),
        ('004',other_buyer,t - INTERVAL 11 DAY,'COMPLETED'),
        ('005',buyer,t - INTERVAL 20 DAY,'COMPLETED'),
        ('006',buyer,t - INTERVAL 4 DAY,'DELIVERED'),
        ('007',buyer,t - INTERVAL 2 DAY,'SHIPPING'),
        ('008',buyer,t - INTERVAL 3 HOUR,'PENDING');

    -- NULL ratings on completed parcels allow the customer to submit new reviews.
    CREATE TEMPORARY TABLE demo_lines (
        ref CHAR(3), item VARCHAR(32), qty INT, stars INT, feedback VARCHAR(500),
        reply VARCHAR(500), with_photo BOOLEAN, PRIMARY KEY(ref,item)
    );
    INSERT INTO demo_lines VALUES
        ('001','IP13-128',1,NULL,NULL,NULL,0),
        ('001','LAMP',1,NULL,NULL,NULL,0),
        ('001','POT',2,5,'Chậu nhỏ vừa kệ sách, màu bên ngoài giống ảnh.',NULL,1),
        ('002','PODS',1,4,'Kết nối nhanh, hộp sạc nhỏ gọn. Mình muốn có thêm túi đựng.',
            'Cảm ơn bạn đã góp ý, shop sẽ xem xét bổ sung túi đựng.',1),
        ('002','SHIRT-L',1,5,'Áo vừa vai, giặt lần đầu không bị phai màu.',NULL,0),
        ('003','IP13-256',1,5,'Mình quay video buổi tối khá rõ. Bản 256 GB thoải mái lưu ảnh.',
            'Cảm ơn Linh đã chia sẻ trải nghiệm với shop!',1),
        ('003','PUMA-39',1,4,'Đế êm, phần mũi hơi ôm khi đi với tất dày.',NULL,1),
        ('004','LAMP',1,4,'Ánh sáng dễ chịu, dây nguồn hơi ngắn với bàn của mình.',
            'Cảm ơn bạn, Mộc đã ghi nhận góp ý về chiều dài dây.',0),
        ('004','PODS',1,5,'Đeo họp cả buổi sáng vẫn dễ chịu.',NULL,0),
        ('005','IP13-128',1,4,'Máy chạy mượt, shop gói hàng kỹ.',NULL,0),
        ('005','BAG',1,5,'Đựng vừa sổ A4 và bình nước nhỏ.',NULL,0),
        ('006','BLEND',1,NULL,NULL,NULL,0),
        ('007','FLEX',1,NULL,NULL,NULL,0),
        ('008','LUNCH',2,NULL,NULL,NULL,0);

    CREATE TEMPORARY TABLE demo_sales AS
    SELECT d.ref,d.customer,d.placed,d.phase,v.id AS variant,p.shop_id,l.qty,v.price*l.qty AS amount
    FROM demo_lines l JOIN demo_orders d ON d.ref=l.ref
    JOIN product_variants v ON v.sku=CONCAT('DEMO-',l.item) JOIN products p ON p.id=v.product_id;
    IF (SELECT COUNT(*) FROM demo_sales) <> (SELECT COUNT(*) FROM demo_lines) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unknown demo SKU or order';
    END IF;
    INSERT INTO orders(order_code,user_id,receiver_name,receiver_phone,province,ward,address_detail,
                       subtotal,shipping_fee,total_amount,payment_method,payment_status,created_at,updated_at)
    SELECT CONCAT('UTE-DEMO-',ref),customer,IF(customer=buyer,'Trần Minh An','Nguyễn Khánh Linh'),
           IF(customer=buyer,'0900000001','0900000002'),'TP. Hồ Chí Minh','Phường Thủ Đức',
           IF(customer=buyer,'Phòng A101, khu nhà mẫu UTE','Phòng B205, khu nhà mẫu UTE'),
           SUM(amount),30000*COUNT(DISTINCT shop_id),SUM(amount)+30000*COUNT(DISTINCT shop_id),
           'COD',IF(phase IN ('DELIVERED','COMPLETED'),'SUCCESS','PENDING'),placed,
           placed + INTERVAL FIELD(phase,'SHIPPING','DELIVERED','COMPLETED') DAY
    FROM demo_sales GROUP BY ref,customer,phase,placed ORDER BY placed;
    INSERT INTO shop_orders(shop_order_code,order_id,shop_id,subtotal,shipping_fee,total_amount,
                            seller_revenue,status,created_at,updated_at)
    SELECT CONCAT('SHP-DEMO-',d.ref,'-',d.shop_id),o.id,d.shop_id,SUM(d.amount),30000,SUM(d.amount)+30000,
           SUM(d.amount),d.phase,o.created_at,o.updated_at
    FROM demo_sales d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref)
    GROUP BY d.ref,o.id,d.shop_id,d.phase,o.created_at,o.updated_at;
    INSERT INTO order_items(shop_order_id,variant_id,product_name,variant_name,sku,image_url,unit_price,quantity,total_price)
    SELECT so.id,v.id,p.name,v.name,v.sku,i.image_url,v.price,d.qty,d.amount
    FROM demo_sales d JOIN shop_orders so ON so.shop_order_code=CONCAT('SHP-DEMO-',d.ref,'-',d.shop_id)
    JOIN product_variants v ON v.id=d.variant JOIN products p ON p.id=v.product_id
    JOIN product_images i ON i.product_id=p.id AND i.is_primary=1;

    INSERT INTO order_status_history(shop_order_id,changed_by,old_status,new_status,created_at)
    SELECT so.id,CASE WHEN h.step IN ('PENDING','COMPLETED') THEN o.user_id
                      WHEN h.step='DELIVERED' THEN collector ELSE sh.owner_id END,
           h.prev,h.step,o.created_at + INTERVAL h.hours_elapsed HOUR
    FROM demo_orders d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref)
    JOIN shop_orders so ON so.order_id=o.id JOIN shops sh ON sh.id=so.shop_id
    JOIN (
        SELECT NULL AS prev,'PENDING' AS step,0 AS hours_elapsed
        UNION ALL SELECT 'PENDING','CONFIRMED',4
        UNION ALL SELECT 'CONFIRMED','PROCESSING',8
        UNION ALL SELECT 'PROCESSING','SHIPPING',24
        UNION ALL SELECT 'SHIPPING','DELIVERED',48
        UNION ALL SELECT 'DELIVERED','COMPLETED',72
    ) h ON o.created_at + INTERVAL h.hours_elapsed HOUR <= o.updated_at;

    -- A shipped parcel must have a carrier and tracking history for the manager workflow.
    INSERT INTO shipping_providers(code,name,status)
    SELECT 'UTE_EXPRESS','UTE Express','ACTIVE'
    WHERE NOT EXISTS (SELECT 1 FROM shipping_providers WHERE code='UTE_EXPRESS');

    INSERT INTO shipments(shop_order_id,provider_id,tracking_number,status,shipping_fee,
                          shipped_at,delivered_at,created_at,updated_at)
    SELECT so.id,sp.id,CONCAT('UTEX-',so.shop_order_code),
           IF(d.phase='SHIPPING','IN_TRANSIT','DELIVERED'),so.shipping_fee,
           d.placed + INTERVAL 24 HOUR,IF(d.phase='SHIPPING',NULL,d.placed + INTERVAL 48 HOUR),
           d.placed + INTERVAL 24 HOUR,d.placed + INTERVAL IF(d.phase='SHIPPING',24,48) HOUR
    FROM demo_orders d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref)
    JOIN shop_orders so ON so.order_id=o.id JOIN shipping_providers sp ON sp.code='UTE_EXPRESS'
    WHERE d.phase IN ('SHIPPING','DELIVERED','COMPLETED');

    INSERT INTO shipment_tracking(shipment_id,status,event_at,created_at)
    SELECT s.id,h.step,d.placed + INTERVAL h.hours_elapsed HOUR,d.placed + INTERVAL h.hours_elapsed HOUR
    FROM demo_orders d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref)
    JOIN shop_orders so ON so.order_id=o.id JOIN shipments s ON s.shop_order_id=so.id
    JOIN (
        SELECT 'IN_TRANSIT' AS step,24 AS hours_elapsed
        UNION ALL SELECT 'OUT_FOR_DELIVERY',36
        UNION ALL SELECT 'DELIVERED',48
    ) h ON d.placed + INTERVAL h.hours_elapsed HOUR <= s.updated_at;

    INSERT INTO payments(order_id,transaction_code,method,amount,status,paid_at,created_at,updated_at)
    SELECT o.id,CONCAT('PAY-DEMO-',d.ref),'COD',o.total_amount,o.payment_status,
           IF(o.payment_status='SUCCESS',o.created_at + INTERVAL 2 DAY,NULL),o.created_at,
           IF(o.payment_status='SUCCESS',o.created_at + INTERVAL 2 DAY,o.created_at)
    FROM demo_orders d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref);
    INSERT INTO cod_receipts(payment_id,shop_order_id,collected_by,amount,collected_at)
    SELECT pay.id,so.id,collector,so.total_amount,pay.paid_at
    FROM demo_orders d JOIN payments pay ON pay.transaction_code=CONCAT('PAY-DEMO-',d.ref)
    JOIN shop_orders so ON so.order_id=pay.order_id WHERE pay.status='SUCCESS';

    INSERT INTO inventory_transactions(variant_id,order_item_id,created_by,transaction_type,quantity_delta,
                                       stock_before,stock_after,note,created_at)
    SELECT variant,line_id,customer,'SALE',-qty,remaining+qty,remaining,'Đặt hàng COD',placed
    FROM (
        SELECT d.variant,oi.id AS line_id,d.customer,d.qty,d.placed,
               v.stock_quantity - SUM(d.qty) OVER (PARTITION BY d.variant ORDER BY d.placed,oi.id) AS remaining
        FROM demo_sales d JOIN product_variants v ON v.id=d.variant
        JOIN shop_orders so ON so.shop_order_code=CONCAT('SHP-DEMO-',d.ref,'-',d.shop_id)
        JOIN order_items oi ON oi.shop_order_id=so.id AND oi.variant_id=d.variant
    ) balances ORDER BY placed,line_id;
    UPDATE product_variants v JOIN (
        SELECT variant,SUM(qty) AS sold,COUNT(*) AS changes_count FROM demo_sales GROUP BY variant
    ) d ON d.variant=v.id
    SET v.stock_quantity=v.stock_quantity-d.sold,v.version=v.version+d.changes_count;

    INSERT INTO reviews(order_item_id,user_id,rating,comment,seller_reply,replied_at,created_at,updated_at)
    SELECT oi.id,o.user_id,l.stars,l.feedback,l.reply,IF(l.reply IS NULL,NULL,o.updated_at + INTERVAL 2 DAY),
           o.updated_at + INTERVAL 1 DAY,o.updated_at + INTERVAL IF(l.reply IS NULL,1,2) DAY
    FROM demo_lines l JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',l.ref)
    JOIN shop_orders so ON so.order_id=o.id AND so.status='COMPLETED'
    JOIN order_items oi ON oi.shop_order_id=so.id AND oi.sku=CONCAT('DEMO-',l.item)
    WHERE l.stars IS NOT NULL;
    INSERT INTO review_media(review_id,media_type,media_url,cloudinary_public_id)
    SELECT r.id,'IMAGE',i.image_url,CONCAT('external:demo-review-',r.id)
    FROM demo_lines l JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',l.ref)
    JOIN shop_orders so ON so.order_id=o.id JOIN order_items oi ON oi.shop_order_id=so.id AND oi.sku=CONCAT('DEMO-',l.item)
    JOIN reviews r ON r.order_item_id=oi.id JOIN product_variants v ON v.id=oi.variant_id
    JOIN product_images i ON i.product_id=v.product_id AND i.sort_order=1 WHERE l.with_photo=1;

    -- Preserve the customer's default and any existing basket quantities.
    IF NOT EXISTS (SELECT 1 FROM addresses WHERE user_id=buyer) THEN
        INSERT INTO addresses(user_id,receiver_name,receiver_phone,province,ward,address_detail,is_default)
        SELECT user_id,receiver_name,receiver_phone,province,ward,address_detail,1 FROM orders WHERE order_code='UTE-DEMO-001';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM carts WHERE user_id=buyer) THEN
        INSERT INTO carts(user_id) VALUES (buyer);
    END IF;
    SELECT id INTO basket FROM carts WHERE user_id=buyer;
    IF NOT EXISTS (SELECT 1 FROM cart_items WHERE cart_id=basket) THEN
        INSERT INTO cart_items(cart_id,variant_id,quantity)
        SELECT basket,id,IF(sku='DEMO-LUNCH',2,1) FROM product_variants
        WHERE sku IN ('DEMO-LUNCH','DEMO-SHIRT-M','DEMO-MAG');
    END IF;
    INSERT INTO wishlists(user_id,product_id)
    SELECT buyer,id FROM products WHERE slug IN ('demo-mac14','demo-puma','demo-lamp','demo-mini');

    INSERT INTO notifications(user_id,title,content,type,target_url,created_at)
    SELECT buyer,IF(d.ref='001','Bạn có thể đánh giá sản phẩm','Đơn hàng đang được giao'),
           IF(d.ref='001','Hãy chia sẻ cảm nhận về iPhone 13 Pro và đèn bàn Mộc An.',
              'Tai nghe Beats Flex đã được bàn giao cho đơn vị vận chuyển.'),
           'ORDER',CONCAT('/account/orders/',o.id),o.updated_at
    FROM demo_orders d JOIN orders o ON o.order_code=CONCAT('UTE-DEMO-',d.ref) WHERE d.ref IN ('001','007');

    -- Skip any customer/shop pair that already has a conversation. Times are minutes before t.
    CREATE TEMPORARY TABLE demo_chat (
        shop BIGINT, customer BIGINT, minutes_ago INT, from_shop BOOLEAN, body VARCHAR(500),
        PRIMARY KEY(shop,customer,minutes_ago)
    );
    INSERT INTO demo_chat VALUES
        (tech,buyer,58,0,'Shop ơi, iPhone 13 Pro bản 256 GB còn hàng không?'),
        (tech,buyer,55,1,'Dạ còn ạ. Bạn chọn 256 GB ở mục Dung lượng trên trang sản phẩm nhé.'),
        (tech,buyer,47,0,'Mình muốn mua thêm pin dự phòng, mẫu MagSafe dùng được với máy này chứ?'),
        (tech,buyer,45,1,'Dùng được bạn nhé. Bạn có thể đặt chung để nhận trong cùng một kiện.'),
        (tech,buyer,9,0,'Shop gói riêng phần pin giúp mình để tặng bạn được không?'),
        (tech,other_buyer,180,0,'Tai nghe AirPods đi kèm hộp sạc đúng không shop?'),
        (tech,other_buyer,175,1,'Đúng rồi Linh, hộp sạc có sẵn trong bộ sản phẩm nhé.'),
        (home,buyer,110,0,'Đèn bàn có vừa kệ rộng 40 cm không ạ?'),
        (home,buyer,102,1,'Vừa bạn nhé, chân đèn rộng khoảng 15 cm.'),
        (home,buyer,60,0,'Cảm ơn shop, mình nhận được đèn rồi.'),
        (home,buyer,28,1,'Mộc cảm ơn bạn! Bạn có thể đánh giá đèn trong mục Đơn hàng nhé.'),
        (fashion,buyer,240,0,'Mình thường đi giày cỡ 40, đôi Future Rider nên lấy cỡ nào?'),
        (fashion,buyer,231,1,'Nếu hay đi tất dày, bạn thử đối chiếu thêm cỡ 41 nhé.'),
        (fashion,buyer,227,0,'Mình sẽ đo lại chiều dài chân. Cảm ơn shop!');

    CREATE TEMPORARY TABLE demo_threads AS
    SELECT d.shop,d.customer,MAX(d.minutes_ago) AS first_msg,MIN(d.minutes_ago) AS last_msg,
           MIN(IF(d.from_shop=0,d.minutes_ago,NULL)) AS buyer_read,
           MIN(IF(d.from_shop=1,d.minutes_ago,NULL)) AS seller_read
    FROM demo_chat d LEFT JOIN conversations c ON c.shop_id=d.shop AND c.customer_id=d.customer
    WHERE c.id IS NULL GROUP BY d.shop,d.customer;
    INSERT INTO conversations(shop_id,customer_id,created_at,updated_at)
    SELECT shop,customer,t - INTERVAL first_msg MINUTE,t - INTERVAL last_msg MINUTE FROM demo_threads;
    INSERT INTO conversation_members(conversation_id,user_id,last_read_at,joined_at)
    SELECT c.id,IF(side.seller=1,sh.owner_id,d.customer),
           t - INTERVAL IF(side.seller=1,d.seller_read,d.buyer_read) MINUTE,c.created_at
    FROM demo_threads d JOIN conversations c ON c.shop_id=d.shop AND c.customer_id=d.customer
    JOIN shops sh ON sh.id=d.shop CROSS JOIN (SELECT 0 AS seller UNION ALL SELECT 1) side;
    INSERT INTO messages(conversation_id,sender_id,content,message_type,created_at)
    SELECT c.id,IF(m.from_shop,sh.owner_id,d.customer),m.body,'TEXT',t - INTERVAL m.minutes_ago MINUTE
    FROM demo_threads d JOIN demo_chat m ON m.shop=d.shop AND m.customer=d.customer
    JOIN conversations c ON c.shop_id=d.shop AND c.customer_id=d.customer JOIN shops sh ON sh.id=d.shop
    ORDER BY m.minutes_ago DESC;

    DROP TEMPORARY TABLE demo_threads,demo_chat,demo_sales,demo_lines,demo_orders,demo_skus,demo_catalog;
    COMMIT;
    SELECT 'Demo loaded. Open /products, /account/orders and /account/messages.' AS result;
END$$
DELIMITER ;

CALL load_ute_demo_v1();
DROP PROCEDURE load_ute_demo_v1;

