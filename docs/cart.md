# Giỏ hàng UTECommerce

Khách mua sắm ở [trang sản phẩm](http://localhost:8081/products) và [giỏ hàng](http://localhost:8081/cart). Khách chưa đăng nhập lưu giỏ trên thiết bị. Tài khoản có quyền CUSTOMER dùng MySQL. Xem [Checkout](checkout.md) và [đặt hàng COD](order.md).

## Dữ liệu và quy tắc

- `carts(id, user_id, created_at, updated_at)` có khóa duy nhất trên `user_id`. GET khi chưa có giỏ trả `cartId: null`, `totalQuantity: 0`, `subtotal: 0` và hai mảng trống. Lần thêm thành công đầu tiên tạo giỏ.
- `cart_items(id, cart_id, variant_id, quantity, created_at, updated_at)` có khóa duy nhất trên `(cart_id, variant_id)`. Một sản phẩm có thể có nhiều dòng SKU. Dùng lại schema trong [utecommerce.sql](../database/utecommerce.sql).
- Spring Security xác định người dùng từ JWT qua `ApiSecurity` và `TokenService`. Controller lấy `@AuthenticationPrincipal Long actor`. Server truy vấn dòng theo cả chủ giỏ và ID. Không gửi `userId`, giá hoặc tồn kho từ client.
- Mỗi lần ghi, service khóa hàng `users` của chủ giỏ bằng `PESSIMISTIC_WRITE` trước khi tìm giỏ. Các giao dịch của cùng tài khoản lần lượt đọc số lượng đã lưu gần nhất. Không chỉnh sửa hoặc giữ chỗ tồn kho.
- SKU và sản phẩm phải ACTIVE, sản phẩm APPROVED, chưa xóa mềm, shop ACTIVE, toàn bộ nhánh danh mục hoạt động và thương hiệu hoạt động nếu có. Truy vấn dùng điều kiện chung của catalog, lấy ảnh và thuộc tính theo lô. Ưu tiên ảnh SKU, sau đó ảnh sản phẩm.
- Số lượng là số nguyên dương tối đa 2.147.483.647. Tồn khả dụng bằng `stock_quantity - reserved_quantity`. POST cộng vào dòng cũ, PUT thay thế số lượng. Cả hai đều kiểm tra kết quả cuối cùng. Mọi ID phải là số nguyên dương.
- Giá hiện tại lấy từ `product_variants`. `lineTotal` bằng giá bán nhân số lượng, tính với `BigDecimal`. `totalQuantity` đếm cả dòng không khả dụng để khách biết còn hàng trong giỏ. `subtotal` chỉ cộng dòng có `available=true`. Dòng không đủ hàng hoặc ngừng bán có `unavailableReason`, bị khóa chọn và vẫn xóa được. Khi tồn giảm, khách có thể hạ số lượng xuống mức còn bán.
- Các dòng trả về theo cửa hàng. Trên giao diện, tổng tạm tính chỉ cộng các dòng đang chọn. Xóa tất cả cần xác nhận và xóa các dòng trong giỏ hiện tại.

## API

Dùng `Authorization: Bearer {{accessToken}}` và `Content-Type: application/json`. Mọi thao tác thành công trả HTTP 200 kèm trạng thái hiện tại của giỏ.

| Phương thức | Đường dẫn | Nội dung |
|---|---|---|
| GET | `/api/customer/cart` | Lấy giỏ hiện tại |
| POST | `/api/customer/cart/items` | `{"variantId":12,"quantity":2}` |
| PUT | `/api/customer/cart/items/{cartItemId}` | `{"quantity":3}` |
| DELETE | `/api/customer/cart/items/{cartItemId}` | Xóa một dòng |
| DELETE | `/api/customer/cart` | Xóa toàn bộ dòng của tài khoản |
| POST | `/api/customer/cart/merge` | Gộp từ 1 đến 500 dòng trong mỗi yêu cầu |

Ví dụ yêu cầu gộp giỏ

```json
{"items":[{"variantId":12,"quantity":3},{"variantId":99,"quantity":1}]}
```

Ví dụ kết quả khi SKU 99 hết hàng

```json
{
  "cartId": 1,
  "totalQuantity": 3,
  "subtotal": 450000,
  "shops": [{
    "shopId": 1,
    "shopName": "UTE Fashion",
    "items": [{
      "cartItemId": 10,
      "productId": 5,
      "variantId": 12,
      "productName": "Áo thun nam",
      "sku": "AO-DEN-L",
      "variantName": "Đen L",
      "attributes": ["Màu Đen", "Cỡ L"],
      "imageUrl": null,
      "price": 150000,
      "originalPrice": 200000,
      "quantity": 3,
      "availableStock": 20,
      "lineTotal": 450000,
      "available": true,
      "unavailableReason": null
    }]
  }],
  "rejected": [{"id": 99, "reason": "Hết hàng."}]
}
```

| HTTP | Diễn giải |
|---|---|
| 400 | JSON sai, ID hoặc số lượng sai, danh sách rỗng, chứa null hoặc vượt 500 dòng |
| 401 | Thiếu JWT, JWT hết hạn hoặc bị thu hồi |
| 403 | Tài khoản thiếu quyền CUSTOMER |
| 404 | SKU không công khai khi thêm hoặc dòng không thuộc giỏ hiện tại |
| 409 | Không đủ hàng, SKU ngừng bán khi sửa hoặc có xung đột dữ liệu |

Lỗi nghiệp vụ có dạng `{"message":"Chỉ còn 2 sản phẩm."}`. Spring Security có thể trả 401 hoặc 403 với phần thân rỗng. Khi merge đúng định dạng, từng SKU không đồng bộ được nằm trong `rejected` của kết quả 200. Mã `id` ở đây là `variantId`.

## Khách, đăng nhập và đồng bộ

1. `basket.js` đọc `ute-shop:guest:cart` trong localStorage. Trang giỏ kiểm tra lại giá và tồn qua catalog công khai. Các nút dùng chung chờ thao tác ghi hoàn tất rồi cập nhật badge qua `basket-change`.
2. Sau đăng nhập, trang cửa hàng xác minh ID và vai trò bằng `GET /api/account`. Chỉ CUSTOMER mới gộp giỏ khách và dữ liệu cũ ở `ute-shop:<id>:cart` của chính tài khoản. Khóa `:owner` ghi nhận tài khoản đang đồng bộ phần khách còn lại, tránh nhập sang người khác nếu có lỗi. Trình duyệt có Web Locks sẽ tuần tự hóa thao tác gộp giữa các tab.
3. Với một SKU xuất hiện nhiều lần, kết quả là số lớn nhất giữa các dòng gửi lên và số đang có. Ví dụ giỏ khách có 3, giỏ tài khoản có 2 thì kết quả là 3 kể cả khi gửi lại. Nếu số này vượt tồn, server giữ nguyên dòng cũ, trả lý do và giữ dữ liệu khách chờ xử lý. Quy tắc này khác thao tác POST thêm hàng thông thường.
4. Sau khi server xác nhận, chỉ các dòng thành công và chưa bị thay đổi trên thiết bị mới được dọn. Lỗi kết nối giữ nguyên phần chưa xác nhận. Đăng nhập lại đúng tài khoản để thử lại. Trình duyệt không dùng bản lưu cũ thay cho phản hồi server. Khi đăng xuất hoặc nhận 401, giao diện xóa dữ liệu phiên của tài khoản và không chép giỏ về khu vực khách.
5. Khi khách nhấn thanh toán, giao diện lưu tạm lựa chọn SKU, chuyển đến đăng nhập rồi quay lại giỏ để kiểm tra. Với CUSTOMER, nút thanh toán lưu mảng `cartItemId` vào sessionStorage dưới khóa `ute-shop:<id>:checkout`. Trang `/checkout` đối chiếu với giỏ hiện tại và từ chối nếu thiếu dòng hoặc dòng đã mất khả dụng. Mua ngay chỉ chọn dòng của SKU vừa thêm. Khi đặt hàng, máy chủ kiểm tra lại quyền sở hữu, giá và tồn dưới khóa. Giao dịch thành công chỉ xóa các dòng đã mua.

## Kiểm tra bằng Postman

1. Dùng CSDL thử riêng. Đặt `baseUrl` là `http://localhost:8081`. Gửi POST `{{baseUrl}}/api/auth/login` với `{"email":"{{email}}","password":"{{password}}"}`. Dùng accessToken từ kết quả làm Bearer Token trong Postman. Đặt các giá trị riêng tư ở môi trường cục bộ.
2. Gọi GET `/api/catalog/products` rồi GET `/api/catalog/products/{id}`. Chọn `variants[].id` và kiểm tra `availableQuantity`. ID trong ví dụ chỉ để minh họa.
3. Gọi GET giỏ, POST cùng SKU hai lần, POST một SKU khác của cùng sản phẩm. Kiểm tra hai dòng, tổng số lượng, tổng tiền và tồn trước/sau. Dùng `cartItemId` lấy từ kết quả để PUT và DELETE.
4. Thử số lượng 0, âm, lẻ, vượt tồn và SKU ẩn. Dùng token của khách thứ hai để sửa hoặc xóa dòng thứ nhất, mong đợi 404. Bỏ token để kiểm tra 401 và dùng tài khoản chỉ có SELLER để kiểm tra 403.
5. Gửi hai lần cùng payload merge có một SKU hợp lệ và một SKU hết hàng. So sánh tổng và `rejected`. Kiểm tra DELETE giỏ trên tài khoản thử.

## Kiểm tra trên giao diện

- Trong cửa sổ riêng tư, thêm hàng trên trang chủ, danh sách và chi tiết. Kiểm tra huy hiệu, thêm SKU thứ hai, tăng, giảm, nhập số lượng. Tắt chọn tất cả, chọn theo shop rồi theo dòng và so lại tạm tính.
- Đăng nhập, tải lại, đăng xuất và thử tài khoản thứ hai. Thử chặn POST merge trong DevTools, xác nhận dữ liệu khách còn nguyên rồi mở lại kết nối và đăng nhập lại. Kiểm tra cả màn hình 375 px.
- Giảm tồn hoặc ẩn sản phẩm trong môi trường thử. Tải lại giỏ và kiểm tra dòng đó không chọn được. Xóa dòng, thử hủy và xác nhận xóa tất cả. Chọn một phần giỏ rồi mở checkout, đối chiếu khóa phiên và số dòng. Trước khi đặt, quay về giỏ để xác nhận dữ liệu vẫn còn. Sau khi đặt COD, kiểm tra các dòng chưa mua vẫn còn trong giỏ.
- Chạy `mvn clean test` và `node --test src/test/js/basket.test.mjs`. Xem thêm [Wishlist](wishlist.md).

## SQL chỉ đọc

Thay `1` bằng ID khách thử. So sánh trước và sau khi thêm hàng.

```sql
SELECT c.id AS cart_id, c.user_id, i.id AS cart_item_id, i.variant_id,
       p.shop_id, p.name, v.sku, i.quantity, v.price, i.quantity * v.price AS line_total,
       v.stock_quantity, v.reserved_quantity,
       v.stock_quantity - v.reserved_quantity AS available_stock
FROM carts c
LEFT JOIN cart_items i ON i.cart_id = c.id
LEFT JOIN product_variants v ON v.id = i.variant_id
LEFT JOIN products p ON p.id = v.product_id
WHERE c.user_id = 1
ORDER BY p.shop_id, i.id;

SELECT cart_id, variant_id, COUNT(*) AS duplicates
FROM cart_items GROUP BY cart_id, variant_id HAVING COUNT(*) > 1;
```
