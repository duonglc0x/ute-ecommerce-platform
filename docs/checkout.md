# Checkout cho CUSTOMER

Từ [giỏ hàng](cart.md), khách chọn một hoặc nhiều dòng. **Mua ngay** chỉ chọn dòng của SKU vừa thêm, với số lượng hiện tại trong giỏ. Khách chưa đăng nhập được đưa qua đăng nhập và kiểm tra lại giỏ. Trang `/checkout` đọc `ute-shop:<userId>:checkout` trong sessionStorage. Đây là mảng ID dòng giỏ. Giá, tồn kho, địa chỉ và số lượng lấy lại từ máy chủ.

## Báo giá

`POST /api/customer/checkout/preview` nhận JSON và JWT của CUSTOMER. Ví dụ với một shop (thay ID bằng dữ liệu của tài khoản)

```json
{
  "cartItemIds": [10],
  "addressId": 5,
  "paymentMethod": "COD",
  "shops": [{"shopId": 1, "shippingMethod": "STANDARD", "note": "Giao giờ hành chính"}]
}
```

Chỉ `cartItemIds` bắt buộc khi xem trước. Gửi 1–500 số nguyên dương khác nhau. Phải tìm thấy toàn bộ trong giỏ của người mua. Không thể tự mua từ shop của mình. Hệ thống kiểm tra khả năng bán theo CartService và tồn khả dụng `stock_quantity - reserved_quantity`. Một dòng lỗi làm hỏng toàn bộ báo giá. Xem trước không ghi đơn, thay đổi giỏ hay giữ hàng.

- `GET /api/customer/addresses` lấy sổ địa chỉ. `POST /api/customer/addresses` thêm mới. `PUT /api/customer/addresses/{id}` sửa địa chỉ thuộc tài khoản. Form dùng `receiverName`, `receiverPhone`, `province`, `district`, `ward`, `addressDetail` và `isDefault`.
- Nếu bỏ `addressId`, dịch vụ tìm địa chỉ mặc định. Khi chưa có địa chỉ được chọn, `canPlaceOrder=false` và `quote=null`. Thêm, sửa hoặc chọn địa chỉ sẽ gọi lại preview.
- Tối đa 500 lựa chọn shop. Mỗi shop chỉ xuất hiện một lần và phải có hàng được chọn. Ghi chú tối đa 500 ký tự. Mặc định giao STANDARD và thanh toán COD. Không gọi hãng vận chuyển.
- Schema hiện lưu số tiền giao hàng từng shop, chưa lưu lựa chọn tốc độ. Vì vậy chỉ có STANDARD. Phí nội bộ `checkout.standard-fee` lấy từ `CHECKOUT_STANDARD_FEE`, mặc định 30.000 VND **mỗi shop**, tính một lần dù mua nhiều dòng. Hai shop với tiền hàng 250.000 VND sẽ trả 310.000 VND. Giảm giá hiện bằng 0.

Ví dụ phản hồi `200` rút gọn. Sao chép nguyên `quote` 64 ký tự từ phản hồi thật khi đặt hàng.

```json
{
  "address": {"id": 5, "receiverName": "An"},
  "addresses": [{"id": 5, "receiverName": "An"}],
  "shops": [{
    "shopId": 1, "shopName": "Shop A", "shippingMethod": "STANDARD",
    "note": "Giao giờ hành chính",
    "items": [{"cartItemId": 10, "productId": 3, "variantId": 7, "sku": "AO-L",
               "quantity": 2, "unitPrice": 100000, "lineTotal": 200000, "availableStock": 4}],
    "subtotal": 200000, "shippingFee": 30000, "discountAmount": 0, "totalAmount": 230000
  }],
  "subtotal": 200000, "shippingFee": 30000, "discountAmount": 0, "totalAmount": 230000,
  "paymentMethods": ["COD"], "canPlaceOrder": true, "quote": "<quote từ máy chủ>"
}
```

`quote` là SHA-256 của dữ liệu báo giá gồm tài khoản, địa chỉ, nhóm shop, ID dòng giỏ và SKU, số lượng, đơn giá, phí, STANDARD và COD. Ghi chú không đổi giá. Tồn có thể thay đổi nếu vẫn đủ mua. Khi [tạo đơn](order.md), server kiểm tra lại quyền, tồn và giá dưới khóa rồi so sánh báo giá. JWT xác thực người mua. Không dùng quote để cấp quyền.

## Kiểm thử bằng Postman

1. Đặt `baseUrl=http://localhost:8081`. Đăng nhập `POST {{baseUrl}}/api/auth/login` với JSON chứa `email` và `password` của CUSTOMER thử nghiệm. Dùng `accessToken` làm Bearer Token và chọn Body → raw → JSON cho các lệnh ghi tiếp theo.
2. Thêm hàng có sẵn bằng `POST /api/customer/cart/items` với `{"variantId":7,"quantity":2}`. Gọi `GET /api/customer/cart` và lấy `cartItemId` trong `shops[].items[]`. Đừng dùng ID sản phẩm thay cho dòng giỏ.
3. Lấy địa chỉ, gọi preview với ID thật và đối chiếu từng dòng. Có thể lưu báo giá bằng Post-response script `pm.environment.set("quote", pm.response.json().quote)` khi `canPlaceOrder` bằng true.
4. Làm tiếp theo [mẫu tạo đơn và gửi lại](order.md). Kiểm tra các trường hợp gửi ID trùng, địa chỉ tài khoản khác, chọn shop ngoài đơn, thay đổi số lượng trong giỏ sau preview. Mỗi yêu cầu lỗi phải giữ nguyên tồn và giỏ.

## Kiểm thử trình duyệt

1. Trên [trang sản phẩm](http://localhost:8081/products), thêm hàng vào giỏ và yêu thích rồi đăng nhập. Xác nhận đồng bộ. Thử Mua ngay và kiểm tra chỉ SKU vừa thêm được chọn.
2. Chuẩn bị ba dòng từ ít nhất hai shop. Bỏ chọn một dòng và vào Thanh toán. Đối chiếu hai nhóm, ghi chú riêng và phí từng shop. Thử thêm, sửa, đổi địa chỉ. Không thể gửi khi thiếu địa chỉ.
3. Xác nhận COD một lần. Kiểm tra mã đơn, người nhận, sản phẩm, phí, tổng, trạng thái chờ thanh toán và huy hiệu giỏ còn dòng chưa mua. Tải lại trang thành công, kiểm tra Network chỉ đọc đơn.
4. Mở đơn từ `/account/orders`, tìm mã, lọc PENDING, xem trạng thái và thời gian từng shop. Mở `/order-success?orderId=0` và thử ID của người khác. Cả hai phải hiện lỗi và không hiển thị đơn.
5. Thử đổi số lượng ở tab khác trước khi xác nhận. Đọc báo giá mới sau `409` và xác nhận lại. Nếu mất phản hồi, kiểm tra lịch sử hoặc chọn **Gửi lại yêu cầu trước**. Trình duyệt cần localhost hoặc HTTPS để sinh UUID và cần cho phép lưu phiên.
