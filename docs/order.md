# Đặt hàng COD và tra cứu

## Chuẩn bị MySQL trên Windows

- CSDL trống dùng [schema hiện tại](../database/utecommerce.sql) rồi [seed](../database/seed.sql). Không chạy migration sau khi đã dùng schema này.
- CSDL cũ thiếu cả hai cột thì dừng ứng dụng và chạy [001_order_idempotency.sql](../database/migrations/001_order_idempotency.sql) **một lần trước khi khởi động phiên bản mới**. Không cần nạp lại seed. Migration thêm hai cột nullable và unique index vào `orders`, không sửa giá trị đơn cũ. Nếu chỉ có một phần thay đổi, đối chiếu `SHOW CREATE TABLE orders` trước khi tiếp tục.

Từ thư mục gốc, mở `mysql -u <tài_khoản_dev> -p utecommerce` và dùng đường dẫn phù hợp trong MySQL CLI

```sql
SHOW COLUMNS FROM orders LIKE 'request%';
SHOW INDEX FROM orders WHERE Key_name='uk_order_user_request';
-- Chỉ dùng trên schema cũ chưa có thay đổi trên
SOURCE F:/code/Java_Spring_boot/utecommerce/database/migrations/001_order_idempotency.sql
```

Dùng Java 21, cấu hình `.env` theo [README](../README.md) rồi chạy `mvn spring-boot:run` trong PowerShell. Kiểm tra bằng `mvn clean verify` và `node --test src/test/js/basket.test.mjs`.

## Tạo đơn và gửi lại bằng Postman

Sau [checkout preview](checkout.md), gửi `POST /api/customer/orders` với Bearer Token, `Content-Type: application/json` và `Idempotency-Key: {{orderKey}}`. Tạo một UUID bằng `[guid]::NewGuid().ToString()` trong PowerShell, lưu vào biến môi trường Postman `orderKey` **một lần**. Dùng đúng `addressId`, `quote` và dòng giỏ đã xem.

```json
{
  "cartItemIds": [10],
  "addressId": 5,
  "paymentMethod": "COD",
  "shops": [{"shopId": 1, "shippingMethod": "STANDARD", "note": "Giao giờ hành chính"}],
  "quote": "{{quote}}"
}
```

Phản hồi mẫu `201 Created`

```json
{"orderId":42,"orderCode":"UTE-20261229-EEBF752BFBE940AD9E42A9DC69479A22","totalAmount":230000,"replayed":false}
```

1. Gửi lại cùng khóa và nội dung, kể cả thứ tự mảng. Kỳ vọng `200`, cùng ID và `replayed=true` dù dòng giỏ đã xóa. Đổi ghi chú nhưng giữ khóa phải nhận `409`.
2. Mỗi ý định mua mới có khóa mới. Khi chưa biết server đã commit hay chưa, giữ khóa và body ban đầu. Trang checkout lưu tạm chúng trong `ute-shop:<userId>:pending-order` để người mua chủ động gửi lại sau khi tải lại. Đơn đã mua nằm trong MySQL.
3. Truy cập `GET /api/customer/orders?q=UTE-&status=PENDING&page=0`. Các bộ lọc là tùy chọn. Kết quả `{"items":[...],"page":0,"totalPages":1}` gồm tối đa 8 đơn mới nhất trên mỗi trang. Chỉ cần một shop khớp trạng thái, kết quả vẫn hiển thị các shop khác của đơn.
4. `GET /api/customer/orders/42` trả chi tiết của chủ đơn. Trang `/order-success?orderId=42` và `/account/orders/42` đọc API này. Danh sách không tải địa chỉ và timeline. Ví dụ chi tiết rút gọn

```json
{
  "id": 42, "orderCode": "UTE-20261229-EEBF752BFBE940AD9E42A9DC69479A22",
  "paymentMethod": "COD", "paymentStatus": "PENDING", "totalAmount": 230000,
  "delivery": {"receiverName": "An", "province": "TP.HCM"},
  "shops": [{"shopId": 1, "status": "PENDING", "shippingFee": 30000,
    "items": [{"sku": "AO-L", "quantity": 2, "unitPrice": 100000, "totalPrice": 200000}],
    "history": [{"oldStatus": null, "newStatus": "PENDING", "note": "Khách hàng đặt hàng thành công"}]}]
}
```

| HTTP | Xử lý |
| --- | --- |
| 200 / 201 | Đọc, preview, gửi lại thành công / tạo mới |
| 400 | Kiểm tra JSON, ID trùng, giới hạn số dòng, COD, STANDARD, quote và header UUID |
| 401 / 403 | Đăng nhập lại / tài khoản cần quyền CUSTOMER |
| 404 | Dòng giỏ, địa chỉ hoặc đơn không tồn tại trong tài khoản. Chọn lại dữ liệu của mình |
| 409 | Kiểm tra tồn khả dụng, trạng thái bán, thay đổi báo giá, tự mua hoặc khóa đã dùng với nội dung khác. Xem lại trước khi xác nhận |
| Lỗi mạng hoặc 5xx | Kiểm tra lịch sử, thử lại đúng khóa và nội dung. Không tự tạo khóa mới |

## Giao dịch và tính tiền

`OrderService.createOrder` chạy trong một transaction `READ_COMMITTED`.

1. Khóa người mua từ JWT theo cùng thứ tự với ghi giỏ và địa chỉ. Tra cứu `(user_id, request_key)` trước khi đọc giỏ. `request_hash` lưu SHA-256 của DTO tạo đơn sau deserialize. Khóa duy nhất trong MySQL bảo vệ qua các lần khởi động lại.
2. Với yêu cầu mới, kiểm tra đầu vào, khóa giỏ bằng `PESSIMISTIC_WRITE`. Truy vấn ID SKU thuộc đúng các dòng của giỏ, kiểm tra đủ số lượng rồi khóa SKU theo ID tăng dần. Tính lại preview, gồm quyền sở hữu địa chỉ, giá, điều kiện bán và tồn. Báo giá khác phải xác nhận lại. Không nhận số tiền hoặc trạng thái do client quyết định.
3. Lưu một `orders` với bản chụp địa chỉ, một `shop_orders` mỗi shop và một `order_items` mỗi SKU. Mã UTE, SHP, PAY dùng ngày và UUID, có ràng buộc duy nhất. Tiền dùng BigDecimal. Thành tiền dòng bằng đơn giá nhân số lượng. Tổng shop bằng tổng dòng cộng phí giao trừ giảm shop và giảm nền tảng. Tổng đơn bằng tổng các shop. Các khoản giảm hiện bằng 0.
4. `InventoryService.sale` tham gia transaction hiện tại. Mỗi dòng giảm `stock_quantity` đúng số lượng mua, giữ nguyên `reserved_quantity`, ghi SALE với delta âm, trước/sau, người mua và ID dòng đơn. Tồn sau bán phải đủ cho hàng đã giữ. Không tạo reservation cho COD.
5. Ghi sự kiện đầu mỗi shop và một payment INTERNAL/COD/PENDING cho cả đơn, số tiền bằng tổng đơn, `paid_at` null. Chỉ xóa các dòng vừa mua, đối chiếu số dòng đã xóa. Lỗi ghi hoặc kiểm tra thất bại làm rollback tất cả, kể cả thay đổi kho và khóa yêu cầu.

## SQL đối chiếu trên MySQL

Thay 42 bằng ID nhận từ POST. Đối chiếu mỗi dòng có một SALE, mỗi shop có một PENDING ban đầu, một payment cho đơn và giỏ chỉ mất dòng đã mua. Truy vấn cuối phải trống. `stock_quantity` là tồn hiện tại, có thể khác `stock_after` khi có giao dịch sau đó.

```sql
SET @oid = 42;
SELECT id, order_code, user_id, subtotal, shipping_fee, discount_amount,
       total_amount, payment_method, payment_status FROM orders WHERE id=@oid;
SELECT id, shop_order_code, shop_id, status, subtotal, shipping_fee, shop_discount,
       platform_discount, commission_amount, seller_revenue, total_amount
FROM shop_orders WHERE order_id=@oid;
SELECT s.id, i.sku, i.quantity, i.unit_price, i.total_price, v.stock_quantity,
       v.reserved_quantity, t.transaction_type, t.quantity_delta, t.stock_before, t.stock_after
FROM shop_orders s JOIN order_items i ON i.shop_order_id=s.id
JOIN product_variants v ON v.id=i.variant_id
LEFT JOIN inventory_transactions t ON t.order_item_id=i.id
WHERE s.order_id=@oid ORDER BY s.id,i.id,t.id;
SELECT h.shop_order_id, h.old_status, h.new_status, h.changed_by, h.created_at
FROM order_status_history h JOIN shop_orders s ON s.id=h.shop_order_id
WHERE s.order_id=@oid ORDER BY h.created_at,h.id;
SELECT provider, method, amount, status, paid_at FROM payments WHERE order_id=@oid;
SELECT ci.id, ci.variant_id, ci.quantity FROM orders o JOIN carts c ON c.user_id=o.user_id
JOIN cart_items ci ON ci.cart_id=c.id WHERE o.id=@oid;
SELECT user_id, request_key, COUNT(*) AS occurrences FROM orders
WHERE request_key IS NOT NULL GROUP BY user_id, request_key HAVING COUNT(*)>1;
```

## Kiểm tra cạnh tranh trên MySQL riêng

Dùng tài khoản và hàng thử riêng. Cho hai người cùng preview SKU chỉ còn một đơn vị khả dụng, gửi đồng thời với khóa riêng. Kỳ vọng một `201` và một `409`, đúng một SALE. Với cùng người, cùng khóa và body, kỳ vọng `201` và `200` cho cùng ID. Với hai khóa khác nhau cùng dòng giỏ, yêu cầu sau không còn dòng để mua. Kiểm tra thêm hai người mua cùng hai SKU theo thứ tự ngược. Kiểm thử H2 giúp bắt hồi quy, cần kiểm tra khóa trên InnoDB riêng. Xem thêm [hợp đồng Seller](order-integration.md).
