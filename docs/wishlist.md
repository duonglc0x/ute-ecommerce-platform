# Danh sách yêu thích UTECommerce

[Trang yêu thích](http://localhost:8081/account/wishlist) dùng cùng trạng thái với nút trái tim ở trang chủ, danh sách sản phẩm, khuyến mãi và chi tiết. Mỗi mục là một **sản phẩm**, kể cả khi sản phẩm có nhiều màu hoặc kích cỡ.

## Lưu trữ và nghiệp vụ

- Bảng `wishlists(user_id, product_id, created_at)` liên kết `users` và `products`. Entity `Wishlist` dùng `@EmbeddedId WishlistId` và `@MapsId` cho khóa chính `(user_id, product_id)`. Giữ nguyên [schema](../database/utecommerce.sql).
- API lấy ID tài khoản từ JWT và chỉ cho phép CUSTOMER. Các thao tác ghi chạy trong giao dịch, khóa chủ danh sách trước khi kiểm tra trùng. PUT lặp lại giữ nguyên thời gian lưu ban đầu. DELETE chỉ tác động khóa thuộc người gọi, kể cả khi tài khoản khác đã lưu cùng sản phẩm.
- Xếp theo `created_at` giảm dần, sau đó theo `product_id` giảm dần khi trùng thời gian. Đọc theo lô danh sách SKU, shop, thương hiệu và ảnh. Ưu tiên ảnh chính, sau đó dùng ảnh SKU đầu tiên nếu có.
- Khi thêm mới, sản phẩm phải xuất hiện trong catalog, có SKU hoạt động, sản phẩm ACTIVE, APPROVED, chưa xóa, shop và cây danh mục hoạt động. Thương hiệu nếu có phải hoạt động. Sản phẩm tạm hết hàng vẫn có thể được yêu thích.
- `price` và `originalPrice` lấy từ SKU hiển thị rẻ nhất. `availableQuantity` là tổng tồn khả dụng của các SKU đang bán. Khi chỉ có một SKU đang bán, `variantId` cho phép thêm nhanh sau khi kiểm tra lại catalog. Nếu có nhiều SKU, chọn **Chọn loại** để mở trang chi tiết và chọn đúng SKU. Nếu không còn SKU hiển thị, mục đã lưu có `published=false`, vẫn có thể bỏ yêu thích.
- `GET /ids` cung cấp toàn bộ trạng thái trái tim trong một lần tải trang. Sau khi PUT hoặc DELETE thành công, giao diện dùng dữ liệu mới và phát `basket-change` để cập nhật huy hiệu cùng các nút. Khi ghi lỗi, giao diện giữ nguyên trạng thái trước thao tác.

## API

Gửi `Authorization: Bearer {{accessToken}}`. Các ID là số nguyên dương. Không truyền `userId` hoặc `variantId` vào API yêu thích.

| Phương thức | Đường dẫn | Kết quả HTTP 200 |
|---|---|---|
| GET | `/api/customer/wishlist` | Toàn bộ danh sách |
| PUT | `/api/customer/wishlist/{productId}` | Lưu sản phẩm, trả danh sách hiện tại |
| DELETE | `/api/customer/wishlist/{productId}` | Bỏ sản phẩm, kể cả khi đã xóa, trả danh sách hiện tại |
| GET | `/api/customer/wishlist/ids` | Mảng ID, ví dụ `[5,3]` |
| POST | `/api/customer/wishlist/merge` | Danh sách sau khi gộp và các mục chưa lưu được |

Ví dụ PUT `/api/customer/wishlist/5` không cần body. Với POST merge, đặt `Content-Type: application/json` và gửi từ 1 đến 500 ID mỗi lần.

```json
{"productIds":[5,5,99]}
```

Ví dụ phản hồi khi sản phẩm 5 có hai SKU và sản phẩm 99 không hiển thị

```json
{
  "items": [{
    "productId": 5,
    "productName": "Áo thun nam",
    "imageUrl": null,
    "brandName": "UTE",
    "shopName": "UTE Fashion",
    "price": 150000,
    "originalPrice": 200000,
    "variantCount": 2,
    "variantId": null,
    "availableQuantity": 20,
    "published": true
  }],
  "rejected": [{"id": 99, "reason": "Sản phẩm không còn hiển thị."}]
}
```

Danh sách trống trả `{"items":[],"rejected":[]}`. Lỗi nghiệp vụ có dạng `{"message":"Không tìm thấy sản phẩm."}`.

| HTTP | Diễn giải |
|---|---|
| 400 | ID không hợp lệ, JSON lỗi, danh sách rỗng, có null hoặc vượt 500 ID |
| 401 | Thiếu JWT, hết hạn hoặc đã thu hồi |
| 403 | Tài khoản không có vai trò CUSTOMER |
| 404 | PUT sản phẩm chưa lưu và không có trong catalog |
| 409 | Xung đột ghi dữ liệu, tải lại trước khi thử lại |

401 và 403 từ Spring Security có thể không kèm JSON. Khi gộp, ID hợp lệ về định dạng nhưng không thể thêm được trả trong `rejected` cùng HTTP 200, không làm mất các mục đã đồng bộ.

## Khách và đăng nhập

Khách lưu bản tóm tắt sản phẩm vào `ute-shop:guest:favorites` trong localStorage. Tại lần đăng nhập CUSTOMER, sau khi xác minh `GET /api/account`, trình duyệt gửi các ID khách và đọc khóa cũ `ute-shop:<id>:favorites` của đúng tài khoản. Không lấy ID từ tên đăng nhập hoặc từ dữ liệu sản phẩm.

Server loại trùng, giữ mục đã lưu, thêm các mục mới theo thứ tự danh sách khách. Trình duyệt chỉ xóa mục cục bộ đã được xác nhận và chưa bị sửa trong lúc chờ. Nếu mất kết nối hoặc có mục bị từ chối, phần chưa đồng bộ được giữ lại. Khóa `:owner` gắn phần khách đang chờ với tài khoản đã thử đồng bộ. Đăng nhập lại tài khoản đó để thử lại. Đăng xuất và phản hồi 401 xóa bộ nhớ tài khoản, không chuyển danh sách server sang khách.

## Kiểm thử bằng Postman

1. Dùng tài khoản thử CUSTOMER. Gửi POST `http://localhost:8081/api/auth/login` với `{"email":"{{email}}","password":"{{password}}"}`. Đặt accessToken trả về làm Bearer Token. Dùng biến riêng tư, không xuất token vào collection chia sẻ.
2. Gọi GET `/api/catalog/products`. Lấy hai `id` sản phẩm đang hiển thị. Dùng PUT lưu sản phẩm thứ nhất hai lần, lưu sản phẩm thứ hai rồi GET danh sách. Kiểm tra thứ tự mới nhất và số lượng mục là 2. So sánh với GET `/ids`.
3. Gửi POST merge hai lần cùng danh sách ID, gồm ID lặp và một sản phẩm không tồn tại. Kiểm tra `rejected` và số mục. Thử số thập phân, ID âm và danh sách rỗng để nhận 400.
4. Dùng tài khoản thử khác để GET và DELETE. Danh sách tài khoản đầu tiên phải giữ nguyên. Xóa một mục hai lần bằng đúng tài khoản. Bỏ JWT để kiểm tra 401, dùng tài khoản chỉ có SELLER để kiểm tra 403.

## Kiểm thử giao diện

- Dùng cửa sổ riêng tư để nhấn trái tim trên trang chủ. Mở `/products`, `/promotions` nếu sản phẩm giảm giá và trang chi tiết. Kiểm tra màu nút, huy hiệu và trang yêu thích.
- Đăng nhập, tải lại và kiểm tra dữ liệu bằng SQL. Mở sản phẩm nhiều SKU bằng **Chọn loại**, chọn biến thể, thêm vào giỏ. Với sản phẩm một SKU còn hàng, nhấn **Thêm giỏ** và kiểm tra badge. Kiểm tra nút bị vô hiệu khi hết hàng.
- Trong DevTools, thử chặn PUT hoặc DELETE, kiểm tra thông báo và trái tim giữ trạng thái trước khi gửi. Thử chặn POST merge, kiểm tra localStorage rồi đăng nhập lại sau khi bỏ chặn.
- Kiểm tra xóa mục cuối, nút tiếp tục mua sắm, giao diện ở 375 px, đăng xuất và đổi tài khoản. Xem thêm [hướng dẫn giỏ hàng](cart.md).

## SQL chỉ đọc

Thay `1` bằng ID khách thử.

```sql
SELECT w.user_id, w.product_id, p.name, s.name AS shop_name, w.created_at
FROM wishlists w
JOIN products p ON p.id = w.product_id
JOIN shops s ON s.id = p.shop_id
WHERE w.user_id = 1
ORDER BY w.created_at DESC, w.product_id DESC;

SELECT user_id, product_id, COUNT(*) AS duplicates
FROM wishlists GROUP BY user_id, product_id HAVING COUNT(*) > 1;
```
