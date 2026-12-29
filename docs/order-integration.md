# Bàn giao đơn hàng cho Hoàng

**Đơn vị xử lý của Seller là `shop_orders.id`.** Một lần đặt hàng có thể chứa nhiều shop. Khi Seller nhận đơn PENDING, hàng đã trừ khỏi kho, tiền COD vẫn chưa thu. Mỗi shop có tiến trình riêng. Các bước sau PENDING bên dưới là đề xuất tích hợp, chưa có API ghi trạng thái Seller trong phần này.

## Dữ liệu cần đọc

| Bảng | Trường và quy ước |
| --- | --- |
| `orders` | `id`, `order_code` duy nhất, `user_id`. Bản chụp `receiver_name`, `receiver_phone`, `province`, `district`, `ward`, `address_detail`. `subtotal`, `shipping_fee`, `discount_amount`, `total_amount` của toàn đơn. `payment_method=COD`, `payment_status=PENDING`. `request_key` và `request_hash` chỉ dùng nội bộ. |
| `shop_orders` | `id`, `shop_order_code` duy nhất, `order_id`, `shop_id`, duy nhất theo cặp đơn và shop. `subtotal`, `shipping_fee`, `shop_discount`, `platform_discount`, `commission_amount`, `total_amount`, `seller_revenue`, `status=PENDING` và `note` của khách cho shop này. Hai bảng đơn có `created_at`, `updated_at`. |
| `order_items` | `id`, `shop_order_id`, `variant_id`, duy nhất theo cặp đơn shop và SKU. Dùng bản chụp `product_name`, `variant_name`, `sku`, `image_url`, `quantity`, `unit_price`, `total_price`, `commission_rate`, `commission_amount`. Không tính lại từ giá catalog mới. |
| `order_status_history` | Mỗi shop bắt đầu với `old_status=NULL`, `new_status=PENDING`, `changed_by` là khách mua, `note` và `created_at`. |
| `payments` | Một giao dịch ban đầu cho `order_id`, INTERNAL/COD/PENDING, `amount=orders.total_amount`, `paid_at=NULL`. |
| `inventory_transactions` | Một SALE âm cho mỗi `order_item_id`, có SKU, số lượng trước/sau và người thực hiện. |

`shop_orders.total_amount` bằng tổng dòng cộng phí vận chuyển trừ hai khoản giảm. `seller_revenue` hiện là tiền hàng trừ hoa hồng, chưa gồm phí vận chuyển và chưa được chi trả. Các khoản giảm hiện bằng 0. Cấu hình hoa hồng có hiệu lực khi `effective_from <= now` và chưa tới `effective_to` hoặc ngày kết thúc trống. Ưu tiên shop + danh mục trực tiếp, shop, danh mục, rồi toàn sàn. Nếu bằng cấp, chọn ngày hiệu lực và ID mới nhất. Không có cấu hình thì 0%. Tính trên từng dòng theo phần trăm rồi làm tròn HALF_UP đến hai chữ số thập phân. Chỉ dùng doanh thu dự kiến này để đối chiếu, chưa ghi nhận tiền đã thu.

## Phân quyền và truy vấn

Xác định shop từ principal bằng `ShopRepository.findByOwner_Id` và kiểm tra quyền SELLER. Giới hạn truy vấn theo shop này kể cả khi truyền mã hoặc ID đơn. Chỉ trả dữ liệu shop được phép xem, thông tin nhận hàng cần để giao và số tiền của shop. Không trả các shop khác hoặc khóa chống trùng.

```sql
-- Thay 1 bằng ID shop đã xác thực
SET @sid = 1;
SELECT s.id, s.shop_order_code, s.order_id, s.status, s.total_amount,
       s.created_at, o.order_code, o.payment_method, o.payment_status
FROM shop_orders s JOIN orders o ON o.id=s.order_id
WHERE s.shop_id=@sid AND s.status='PENDING'
ORDER BY s.created_at DESC,s.id DESC LIMIT 20;
-- Thay 2 bằng ID shop_order
SET @parcel = 2;
SELECT i.sku, i.product_name, i.variant_name, i.quantity, i.unit_price, i.total_price
FROM order_items i JOIN shop_orders s ON s.id=i.shop_order_id
WHERE s.shop_id=@sid AND s.id=@parcel;
```

Dùng lại `ShopOrderRepository.findByShop_IdOrderByCreatedAtDescIdDesc`, `findByShop_IdAndStatus` và `findByOrder_IdAndShop_Id` (tham số đầu là ID đơn tổng). Khi ghi trạng thái, bổ sung truy vấn khóa đơn con theo cả ID và shop. `OrderStatusHistoryRepository.findByShopOrder_IdInOrderByCreatedAtAscIdAsc` đọc timeline theo lô sau khi kiểm tra quyền.

## Vòng đời dự kiến

| Trạng thái | Ý nghĩa | Bước tiếp theo dự kiến |
| --- | --- | --- |
| PENDING | Khách vừa đặt, chờ shop xác nhận | CONFIRMED hoặc CANCELLED khi được phép |
| CONFIRMED | Shop nhận đơn | PROCESSING hoặc CANCELLED nếu chính sách cho phép |
| PROCESSING | Đang chuẩn bị, đóng gói | SHIPPING |
| SHIPPING | Đang vận chuyển | DELIVERED |
| DELIVERED | Đã giao cho khách | COMPLETED hoặc RETURNED sau khi duyệt trả |
| COMPLETED | Kết thúc bình thường | Kết thúc |
| CANCELLED | Đã hủy | Kết thúc |
| RETURNED | Đã nhận hàng trả | Kết thúc, đối soát riêng |

- Trong một transaction, khóa đơn con, kiểm tra chủ shop, trạng thái nguồn và điều kiện chuyển. Cập nhật `shop_orders.status` và thêm đúng một `order_status_history` với `shop_order_id`, `changed_by` từ JWT, trạng thái cũ, mới, ghi chú và thời điểm. Giữ nguyên sự kiện cũ. Ghi chú lịch sử hiển thị cho khách nên tránh chứa dữ liệu nội bộ. Retry cùng thao tác không được thêm sự kiện lần hai.
- **Không trừ kho lần nữa khi xác nhận hoặc giao.** `InventoryService.sale` đã chạy trong `OrderService.createOrder`. Nếu triển khai hủy, khóa đơn con, bảo đảm chuyển sang CANCELLED hợp lệ đúng một lần và khóa SKU tăng dần. Hoàn số lượng theo từng dòng trong cùng giao dịch, ghi biến động dương liên kết dòng gốc. Dùng ràng buộc chống lặp phù hợp cho sự kiện hoàn. Không hủy hoặc hoàn kho các shop khác.
- Seller chuyển trạng thái một shop không tự chuyển cả đơn sang đã thanh toán. Payment cần quy tắc đối soát COD cho nhiều shop trước khi cập nhật `payments` và `orders.payment_status`.

## Điểm tích hợp và file chung

`CheckoutService.preview` và `OrderService.createOrder` thuộc phía khách. `GET /api/customer/orders` và `GET /api/customer/orders/{id}` dùng `CustomerAccountService.history/detail` để kiểm chứng thay đổi bằng tài khoản người mua. Seller cần endpoint phân quyền riêng và DTO giới hạn theo shop. Xem [API và SQL kiểm tra](order.md).

Phối hợp trước khi sửa `database/utecommerce.sql`, `database/migrations/`, entity Order/ShopOrder/OrderItem, `ShopOrderStatus.java`, các repository đơn, `InventoryService.java`, `CustomerAccountService.java`, `CustomerAccount.java`, `account.js` và README. Giữ nguyên migration 001 đã áp dụng, tạo file kế tiếp nếu cần.

Ngày 3 có thể mở rộng phương thức và giao dịch thanh toán từ payment ban đầu. Với voucher, cần kiểm tra lại điều kiện và lượt dùng trong transaction, phân bổ giảm shop/sàn, tính lại hoa hồng và tổng, đưa thay đổi ảnh hưởng đến số tiền vào quote trước khi yêu cầu khách xác nhận. Hiện chưa có thu tiền, voucher thực, hủy, hoàn, payout hoặc chuyển trạng thái Seller.
