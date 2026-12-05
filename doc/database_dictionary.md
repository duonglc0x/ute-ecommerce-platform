# UTECommerce – Từ điển dữ liệu (Data Dictionary)

Nguồn: `utecommerce_schema.sql` (MySQL 8.0.16+, InnoDB, utf8mb4). Tài liệu mô tả cấu trúc hiện có, không thay đổi SQL. Công dụng nghiệp vụ được diễn giải từ tên cột, ràng buộc và ghi chú trong schema. Các ví dụ không phải dữ liệu đã được khởi tạo.

## Quy ước

- PK: khóa chính; FK: khóa ngoại; UNIQUE: duy nhất; NOT NULL: bắt buộc; NULL: có thể bỏ trống nếu không có ràng buộc khác.
- AUTO_INCREMENT: tự tăng; DEFAULT: giá trị mặc định; CHECK: điều kiện kiểm tra; INDEX: chỉ mục; GENERATED: cột sinh tự động.
- Cột PK mặc nhiên không NULL. Các ràng buộc ghép được ghi nguyên văn dưới mỗi bảng.
- DATETIME(6) có độ chính xác micro giây. Script đặt múi giờ phiên kết nối là UTC; ứng dụng cần thống nhất cách lưu thời gian.

## Mục lục

1. Xác thực và phân quyền (5 bảng): `users`, `roles`, `user_roles`, `refresh_tokens`, `verification_tokens`
2. Cửa hàng (3 bảng): `shops`, `shop_bank_accounts`, `commission_configs`
3. Sản phẩm (9 bảng): `categories`, `brands`, `products`, `product_images`, `product_variants`, `attributes`, `attribute_values`, `variant_attribute_values`, `product_specifications`
4. Giỏ hàng (2 bảng): `carts`, `cart_items`
5. Tồn kho (2 bảng): `inventory_transactions`, `stock_reservations`
6. Đơn hàng (5 bảng): `orders`, `shop_orders`, `order_items`, `order_status_history`, `order_cancel_requests`
7. Thanh toán (4 bảng): `payments`, `payment_sessions`, `refunds`, `seller_payouts`
8. Vận chuyển và địa chỉ (4 bảng): `addresses`, `shipping_providers`, `shipments`, `shipment_tracking`
9. Khuyến mãi (3 bảng): `vouchers`, `voucher_usages`, `voucher_products`
10. Đánh giá (2 bảng): `reviews`, `review_media`
11. Chat và thông báo (4 bảng): `conversations`, `conversation_members`, `messages`, `notifications`
12. Tiện ích và quản trị (5 bảng): `wishlists`, `product_views`, `audit_logs`, `banners`, `system_settings`

## 1. Xác thực và phân quyền

### 1.1. `users`

**Công dụng:** Lưu tài khoản và hồ sơ người dùng, dùng cho đăng nhập và các nghiệp vụ mua bán.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `email` | `VARCHAR(255)` | `NOT NULL UNIQUE` | Địa chỉ email dùng nhận diện tài khoản và đăng nhập. |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | Mật khẩu đã băm, không lưu mật khẩu gốc. |
| `full_name` | `VARCHAR(255)` | `NOT NULL` | Họ tên người dùng. |
| `phone` | `VARCHAR(20)` | NULL | Số điện thoại liên hệ. |
| `avatar_url` | `VARCHAR(500)` | NULL | URL ảnh đại diện. |
| `avatar_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên ảnh đại diện trên Cloudinary. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái tài khoản: ACTIVE, INACTIVE, BANNED, PENDING. |
| `email_verified` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Đã xác minh email hay chưa. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
CHECK(status IN ('ACTIVE','INACTIVE','BANNED','PENDING'))
```

### 1.2. `roles`

**Công dụng:** Danh mục vai trò phân quyền; ví dụ CUSTOMER, SELLER, ADMIN.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `name` | `VARCHAR(50)` | `NOT NULL UNIQUE` | Tên vai trò, ví dụ CUSTOMER, SELLER, ADMIN. |
| `description` | `VARCHAR(255)` | NULL | Nội dung mô tả. |

### 1.3. `user_roles`

**Công dụng:** Bảng trung gian gán nhiều vai trò cho một người dùng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `role_id` | `BIGINT` | `NOT NULL` | Vai trò được gán. |
| `assigned_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm gán vai trò. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
PRIMARY KEY(user_id,role_id),
FOREIGN KEY(user_id) REFERENCES users(id),
FOREIGN KEY(role_id) REFERENCES roles(id)
```

### 1.4. `refresh_tokens`

**Công dụng:** Lưu hash refresh token, thời hạn và trạng thái thu hồi phiên đăng nhập.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `token_hash` | `VARCHAR(255)` | `CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE` | Giá trị băm của token, không lưu token thô. |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm hết hạn. |
| `revoked_at` | `DATETIME(6)` | NULL | Thời điểm thu hồi token; NULL nếu chưa thu hồi. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
INDEX ix_refresh_expiry(expires_at)
```

### 1.5. `verification_tokens`

**Công dụng:** Quản lý token xác minh email hoặc đặt lại mật khẩu theo mục đích.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `token_hash` | `VARCHAR(255)` | `CHARACTER SET ascii COLLATE ascii_bin NOT NULL` | Giá trị băm của token, không lưu token thô. |
| `purpose` | `VARCHAR(30)` | `NOT NULL` | Mục đích sử dụng token. |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm hết hạn. |
| `used_at` | `DATETIME(6)` | NULL | Thời điểm token đã được sử dụng; NULL nếu chưa dùng. |
| `attempts` | `INT` | `NOT NULL DEFAULT 0` | Số lần thử xác minh. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
INDEX ix_verification_user(user_id,purpose,expires_at),
CHECK(attempts>=0)
```


## 2. Cửa hàng

### 2.1. `shops`

**Công dụng:** Hồ sơ cửa hàng, chủ sở hữu và trạng thái kiểm duyệt. Mỗi chủ sở hữu tối đa một shop.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `owner_id` | `BIGINT` | `NOT NULL UNIQUE` | Chủ sở hữu cửa hàng. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `slug` | `VARCHAR(255)` | `NOT NULL UNIQUE` | Chuỗi định danh thân thiện với URL. |
| `description` | `TEXT` | NULL | Nội dung mô tả. |
| `logo_url` | `VARCHAR(500)` | NULL | URL logo. |
| `logo_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên logo trên Cloudinary. |
| `banner_url` | `VARCHAR(500)` | NULL | URL ảnh bìa cửa hàng. |
| `banner_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên ảnh bìa trên Cloudinary. |
| `phone` | `VARCHAR(20)` | NULL | Số điện thoại liên hệ. |
| `address` | `VARCHAR(500)` | NULL | Địa chỉ cửa hàng. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái shop: PENDING, ACTIVE, REJECTED, SUSPENDED. |
| `rejection_reason` | `TEXT` | NULL | Lý do bị từ chối kiểm duyệt. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(owner_id) REFERENCES users(id),
CHECK(status IN ('PENDING','ACTIVE','REJECTED','SUSPENDED'))
```

### 2.2. `shop_bank_accounts`

**Công dụng:** Thông tin tài khoản ngân hàng nhận doanh thu của cửa hàng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_id` | `BIGINT` | `NOT NULL` | Cửa hàng liên quan. |
| `bank_name` | `VARCHAR(150)` | `NOT NULL` | Tên ngân hàng. |
| `account_number` | `VARCHAR(64)` | `NOT NULL` | Số tài khoản ngân hàng (chuỗi để giữ số 0 đầu). |
| `account_holder` | `VARCHAR(255)` | `NOT NULL` | Tên chủ tài khoản ngân hàng. |
| `is_default` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Đánh dấu bản ghi mặc định. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_id) REFERENCES shops(id),
UNIQUE(shop_id,bank_name,account_number)
```

**Lưu ý nghiệp vụ:** Schema không giới hạn mỗi shop chỉ có một tài khoản mặc định; Service cần đảm bảo nếu nghiệp vụ yêu cầu.

### 2.3. `commission_configs`

**Công dụng:** Cấu hình tỷ lệ chiết khấu theo shop, danh mục và thời gian hiệu lực; quy tắc ưu tiên do Service quyết định.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_id` | `BIGINT` | NULL | Cửa hàng liên quan. |
| `category_id` | `BIGINT` | NULL | Danh mục liên quan. |
| `rate` | `DECIMAL(5,2)` | `NOT NULL` | Tỷ lệ chiết khấu tính theo phần trăm. |
| `effective_from` | `DATETIME(6)` | `NOT NULL` | Thời điểm bắt đầu hiệu lực. |
| `effective_to` | `DATETIME(6)` | NULL | Thời điểm kết thúc hiệu lực; NULL nếu chưa xác định. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_id) REFERENCES shops(id),
FOREIGN KEY(category_id) REFERENCES categories(id),
CHECK(rate BETWEEN 0 AND 100),
CHECK(effective_to IS NULL OR effective_to>effective_from)
```

**Lưu ý nghiệp vụ:** Cả shop_id và category_id có thể NULL; phạm vi mặc định và thứ tự ưu tiên cần quy định ở Service.


## 3. Sản phẩm

### 3.1. `categories`

**Công dụng:** Danh mục sản phẩm phân cấp thông qua quan hệ tự tham chiếu.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `parent_id` | `BIGINT` | NULL | Danh mục cha; NULL nếu là danh mục gốc. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `slug` | `VARCHAR(255)` | `NOT NULL UNIQUE` | Chuỗi định danh thân thiện với URL. |
| `description` | `TEXT` | NULL | Nội dung mô tả. |
| `image_url` | `VARCHAR(500)` | NULL | URL hình ảnh. |
| `image_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên ảnh trên Cloudinary. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(parent_id) REFERENCES categories(id)
```

### 3.2. `brands`

**Công dụng:** Danh mục thương hiệu dùng chung cho sản phẩm.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `slug` | `VARCHAR(255)` | `NOT NULL UNIQUE` | Chuỗi định danh thân thiện với URL. |
| `description` | `TEXT` | NULL | Nội dung mô tả. |
| `logo_url` | `VARCHAR(500)` | NULL | URL logo. |
| `logo_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên logo trên Cloudinary. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

### 3.3. `products`

**Công dụng:** Thông tin chung của sản phẩm, không lưu giá và tồn kho theo SKU.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_id` | `BIGINT` | `NOT NULL` | Cửa hàng liên quan. |
| `category_id` | `BIGINT` | `NOT NULL` | Danh mục liên quan. |
| `brand_id` | `BIGINT` | NULL | Thương hiệu sản phẩm. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `slug` | `VARCHAR(255)` | `NOT NULL UNIQUE` | Chuỗi định danh thân thiện với URL. |
| `description` | `LONGTEXT` | NULL | Nội dung mô tả. |
| `short_description` | `VARCHAR(1000)` | NULL | Mô tả ngắn sản phẩm. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'DRAFT'` | Trạng thái bán: DRAFT, ACTIVE, INACTIVE, ARCHIVED. |
| `approval_status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái kiểm duyệt: PENDING, APPROVED, REJECTED. |
| `rejection_reason` | `TEXT` | NULL | Lý do bị từ chối kiểm duyệt. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |
| `deleted_at` | `DATETIME(6)` | NULL | Thời điểm xóa mềm; NULL nếu chưa xóa. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_id) REFERENCES shops(id),
FOREIGN KEY(category_id) REFERENCES categories(id),
FOREIGN KEY(brand_id) REFERENCES brands(id),
INDEX ix_products_catalog(category_id,status,approval_status),
INDEX ix_products_shop(shop_id,status),
CHECK(status IN ('DRAFT','ACTIVE','INACTIVE','ARCHIVED')),
CHECK(approval_status IN ('PENDING','APPROVED','REJECTED'))
```

### 3.4. `product_images`

**Công dụng:** Danh sách ảnh sản phẩm; lưu URL và mã tài nguyên Cloudinary, giới hạn tối đa một ảnh chính.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |
| `image_url` | `VARCHAR(500)` | `NOT NULL` | URL hình ảnh. |
| `public_id` | `VARCHAR(255)` | `NOT NULL` | Mã tài nguyên hình ảnh trên Cloudinary. |
| `is_primary` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Đánh dấu ảnh đại diện chính của sản phẩm. |
| `sort_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị. |
| `primary_product_id` | `BIGINT` | `GENERATED ALWAYS AS (CASE WHEN is_primary=1 THEN product_id ELSE NULL END) STORED UNIQUE` | Cột sinh tự động: bằng product_id nếu là ảnh chính, ngược lại NULL; UNIQUE giới hạn một ảnh chính. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(product_id) REFERENCES products(id),
INDEX ix_product_images(product_id,sort_order)
```

### 3.5. `product_variants`

**Công dụng:** Biến thể bán hàng theo SKU, chứa giá, số lượng tồn và số lượng đang giữ.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |
| `sku` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã định danh biến thể hàng hóa. |
| `name` | `VARCHAR(255)` | NULL | Tên biến thể, ví dụ Đen / XL. |
| `price` | `DECIMAL(15,2)` | `NOT NULL` | Giá bán hiện tại của biến thể. |
| `original_price` | `DECIMAL(15,2)` | NULL | Giá gốc trước giảm giá, nếu có. |
| `stock_quantity` | `INT` | `NOT NULL DEFAULT 0` | Tổng số lượng tồn kho hiện tại, bao gồm lượng đang giữ. |
| `reserved_quantity` | `INT` | `NOT NULL DEFAULT 0` | Số lượng đang giữ cho các đơn; khả dụng = stock_quantity - reserved_quantity. |
| `weight_gram` | `INT` | NULL | Khối lượng biến thể tính bằng gram. |
| `image_url` | `VARCHAR(500)` | NULL | URL hình ảnh. |
| `image_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên ảnh trên Cloudinary. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `version` | `BIGINT` | `NOT NULL DEFAULT 0` | Phiên bản bản ghi phục vụ optimistic locking của JPA. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(product_id) REFERENCES products(id),
INDEX ix_variants_product(product_id,status),
CHECK(price>=0),
CHECK(original_price IS NULL OR original_price>=price),
CHECK(stock_quantity>=0 AND reserved_quantity BETWEEN 0 AND stock_quantity),
CHECK(weight_gram IS NULL OR weight_gram>=0)
```

**Lưu ý nghiệp vụ:** Sản phẩm không có tùy chọn vẫn cần một SKU mặc định theo quy tắc Service.

### 3.6. `attributes`

**Công dụng:** Định nghĩa loại thuộc tính tạo biến thể, ví dụ màu sắc hoặc kích thước.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên loại thuộc tính, ví dụ Màu sắc. |
| `code` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã định danh nghiệp vụ. |
| `display_type` | `VARCHAR(30)` | `NOT NULL DEFAULT 'TEXT'` | Kiểu hiển thị thuộc tính trên giao diện, mặc định TEXT. |

### 3.7. `attribute_values`

**Công dụng:** Các giá trị hợp lệ của từng thuộc tính, ví dụ BLACK hoặc XL.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `attribute_id` | `BIGINT` | `NOT NULL` | Loại thuộc tính. |
| `value` | `VARCHAR(255)` | `NOT NULL` | Giá trị của thuộc tính hoặc thông số. |
| `display_value` | `VARCHAR(255)` | NULL | Nhãn hiển thị thân thiện của giá trị thuộc tính. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(attribute_id) REFERENCES attributes(id),
UNIQUE(attribute_id,value),
UNIQUE(id,attribute_id)
```

### 3.8. `variant_attribute_values`

**Công dụng:** Gắn giá trị thuộc tính vào biến thể, tối đa một giá trị cho mỗi loại thuộc tính trên một biến thể.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `variant_id` | `BIGINT` | `NOT NULL` | Biến thể SKU liên quan. |
| `attribute_value_id` | `BIGINT` | `NOT NULL` | Giá trị thuộc tính được chọn. |
| `attribute_id` | `BIGINT` | `NOT NULL` | Loại thuộc tính. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
PRIMARY KEY(variant_id,attribute_value_id),
UNIQUE(variant_id,attribute_id),
FOREIGN KEY(variant_id) REFERENCES product_variants(id),
FOREIGN KEY(attribute_value_id,attribute_id) REFERENCES attribute_values(id,attribute_id)
```

**Lưu ý nghiệp vụ:** FK ghép bảo đảm giá trị thuộc đúng loại thuộc tính. Service cần chống trùng toàn bộ tổ hợp biến thể.

### 3.9. `product_specifications`

**Công dụng:** Thông số mô tả không nhất thiết tạo SKU, ví dụ chất liệu hoặc tác giả.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên thông số, ví dụ Chất liệu. |
| `value` | `TEXT` | `NOT NULL` | Giá trị của thuộc tính hoặc thông số. |
| `sort_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(product_id) REFERENCES products(id),
UNIQUE(product_id,name)
```


## 4. Giỏ hàng

### 4.1. `carts`

**Công dụng:** Giỏ hàng của người dùng, tối đa một giỏ mỗi người.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL UNIQUE` | Người dùng liên quan. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id)
```

### 4.2. `cart_items`

**Công dụng:** Các biến thể và số lượng trong giỏ hàng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `cart_id` | `BIGINT` | `NOT NULL` | Giỏ hàng chứa dòng hàng. |
| `variant_id` | `BIGINT` | `NOT NULL` | Biến thể SKU liên quan. |
| `quantity` | `INT` | `NOT NULL` | Số lượng đơn vị sản phẩm. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(cart_id) REFERENCES carts(id) ON DELETE CASCADE,
FOREIGN KEY(variant_id) REFERENCES product_variants(id),
UNIQUE(cart_id,variant_id),
CHECK(quantity>0)
```


## 5. Tồn kho

### 5.1. `inventory_transactions`

**Công dụng:** Nhật ký thay đổi số lượng tồn kho theo biến thể.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `variant_id` | `BIGINT` | `NOT NULL` | Biến thể SKU liên quan. |
| `order_item_id` | `BIGINT` | NULL | Chi tiết đơn hàng liên quan. |
| `created_by` | `BIGINT` | NULL | Người thực hiện giao dịch tồn kho. |
| `transaction_type` | `VARCHAR(30)` | `NOT NULL` | Loại giao dịch thay đổi tồn kho. |
| `quantity_delta` | `INT` | `NOT NULL` | Lượng thay đổi tồn kho có dấu: dương tăng, âm giảm. |
| `stock_before` | `INT` | `NOT NULL` | Tồn kho trước giao dịch. |
| `stock_after` | `INT` | `NOT NULL` | Tồn kho sau giao dịch. |
| `note` | `TEXT` | NULL | Ghi chú bổ sung. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(variant_id) REFERENCES product_variants(id),
FOREIGN KEY(order_item_id) REFERENCES order_items(id),
FOREIGN KEY(created_by) REFERENCES users(id),
INDEX ix_inventory_history(variant_id,created_at),
CHECK(stock_before>=0 AND stock_after>=0 AND stock_after=stock_before+quantity_delta)
```

### 5.2. `stock_reservations`

**Công dụng:** Giữ tồn kho tạm thời theo chi tiết đơn hàng, hỗ trợ giải phóng khi hết hạn.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `order_item_id` | `BIGINT` | `NOT NULL UNIQUE` | Chi tiết đơn hàng liên quan. |
| `quantity` | `INT` | `NOT NULL` | Số lượng đơn vị sản phẩm. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'HELD'` | Trạng thái giữ hàng: HELD, CONSUMED, RELEASED, EXPIRED. |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm hết hạn. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(order_item_id) REFERENCES order_items(id),
INDEX ix_reservation_expiry(status,expires_at),
CHECK(quantity>0),
CHECK(status IN ('HELD','CONSUMED','RELEASED','EXPIRED'))
```


## 6. Đơn hàng

### 6.1. `orders`

**Công dụng:** Đơn hàng tổng của một lần checkout, chứa snapshot địa chỉ và tổng tiền thanh toán.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `order_code` | `VARCHAR(50)` | `NOT NULL UNIQUE` | Mã đơn hàng tổng dùng tra cứu. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `receiver_name` | `VARCHAR(255)` | `NOT NULL` | Họ tên người nhận hàng. |
| `receiver_phone` | `VARCHAR(20)` | `NOT NULL` | Số điện thoại người nhận hàng. |
| `province` | `VARCHAR(100)` | `NOT NULL` | Tỉnh hoặc thành phố. |
| `ward` | `VARCHAR(100)` | `NOT NULL` | Phường hoặc xã. |
| `district` | `VARCHAR(100)` | NULL | Quận hoặc huyện (có thể NULL). |
| `address_detail` | `VARCHAR(500)` | `NOT NULL` | Địa chỉ chi tiết như số nhà, đường. |
| `subtotal` | `DECIMAL(15,2)` | `NOT NULL` | Tổng tiền hàng trước phí vận chuyển và giảm giá. |
| `shipping_fee` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Phí vận chuyển. |
| `discount_amount` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền giảm giá thực tế. |
| `total_amount` | `DECIMAL(15,2)` | `NOT NULL` | Tổng tiền phải thanh toán sau khi cộng phí vận chuyển và trừ giảm giá. |
| `payment_method` | `VARCHAR(30)` | `NOT NULL` | Phương thức thanh toán được chọn. |
| `payment_status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái thanh toán tổng hợp của đơn hàng. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
INDEX ix_orders_user(user_id,created_at),
CHECK(subtotal>=0 AND shipping_fee>=0 AND discount_amount>=0 AND total_amount>=0),
CHECK(total_amount=subtotal+shipping_fee-discount_amount)
```

**Lưu ý nghiệp vụ:** Địa chỉ tại đây là snapshot độc lập với addresses. Tổng tiền = subtotal + shipping_fee - discount_amount.

### 6.2. `shop_orders`

**Công dụng:** Tách đơn hàng tổng theo từng cửa hàng để quản lý giao hàng, chiết khấu và doanh thu độc lập.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_code` | `VARCHAR(50)` | `NOT NULL UNIQUE` | Mã đơn hàng của từng shop. |
| `order_id` | `BIGINT` | `NOT NULL` | Đơn hàng tổng liên quan. |
| `shop_id` | `BIGINT` | `NOT NULL` | Cửa hàng liên quan. |
| `subtotal` | `DECIMAL(15,2)` | `NOT NULL` | Tổng tiền hàng trước phí vận chuyển và giảm giá. |
| `shipping_fee` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Phí vận chuyển. |
| `shop_discount` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền giảm giá do cửa hàng tài trợ. |
| `platform_discount` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền giảm giá do sàn tài trợ. |
| `commission_amount` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền chiết khấu sàn. |
| `total_amount` | `DECIMAL(15,2)` | `NOT NULL` | Tổng tiền phải thanh toán sau khi cộng phí vận chuyển và trừ giảm giá. |
| `seller_revenue` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền doanh thu được ghi nhận cho người bán; công thức do nghiệp vụ xác định. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái xử lý: PENDING, CONFIRMED, PROCESSING, SHIPPING, DELIVERED, COMPLETED, CANCELLED, RETURNED. |
| `note` | `TEXT` | NULL | Ghi chú bổ sung. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(order_id) REFERENCES orders(id),
FOREIGN KEY(shop_id) REFERENCES shops(id),
UNIQUE(order_id,shop_id),
INDEX ix_shop_orders_status(shop_id,status,created_at),
CHECK(subtotal>=0 AND shipping_fee>=0 AND shop_discount>=0 AND platform_discount>=0 AND commission_amount>=0 AND total_amount>=0 AND seller_revenue>=0),
CHECK(total_amount=subtotal+shipping_fee-shop_discount-platform_discount),
CHECK(status IN ('PENDING','CONFIRMED','PROCESSING','SHIPPING','DELIVERED','COMPLETED','CANCELLED','RETURNED'))
```

**Lưu ý nghiệp vụ:** Tổng tiền = subtotal + shipping_fee - shop_discount - platform_discount.

### 6.3. `order_items`

**Công dụng:** Chi tiết biến thể đã mua và snapshot tên, ảnh, SKU, giá tại thời điểm đặt hàng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_id` | `BIGINT` | `NOT NULL` | Đơn hàng theo shop liên quan. |
| `variant_id` | `BIGINT` | `NOT NULL` | Biến thể SKU liên quan. |
| `product_name` | `VARCHAR(255)` | `NOT NULL` | Tên sản phẩm tại thời điểm đặt hàng. |
| `variant_name` | `VARCHAR(255)` | NULL | Tên biến thể tại thời điểm đặt hàng. |
| `sku` | `VARCHAR(100)` | `NOT NULL` | Mã SKU tại thời điểm đặt hàng. |
| `image_url` | `VARCHAR(500)` | NULL | URL ảnh sản phẩm tại thời điểm đặt hàng. |
| `unit_price` | `DECIMAL(15,2)` | `NOT NULL` | Đơn giá tại thời điểm mua. |
| `quantity` | `INT` | `NOT NULL` | Số lượng đơn vị sản phẩm. |
| `commission_rate` | `DECIMAL(5,2)` | `NOT NULL DEFAULT 0` | Tỷ lệ chiết khấu áp dụng tại thời điểm mua (%). |
| `commission_amount` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Số tiền chiết khấu sàn. |
| `total_price` | `DECIMAL(15,2)` | `NOT NULL` | Thành tiền của dòng hàng = unit_price × quantity. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
FOREIGN KEY(variant_id) REFERENCES product_variants(id),
UNIQUE(shop_order_id,variant_id),
CHECK(unit_price>=0 AND quantity>0 AND commission_rate BETWEEN 0 AND 100 AND commission_amount>=0),
CHECK(total_price=unit_price*quantity)
```

**Lưu ý nghiệp vụ:** Tên, SKU, ảnh và giá được lưu dạng snapshot; không cập nhật theo catalog sau khi đặt hàng.

### 6.4. `order_status_history`

**Công dụng:** Lịch sử thay đổi trạng thái đơn hàng của shop.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_id` | `BIGINT` | `NOT NULL` | Đơn hàng theo shop liên quan. |
| `changed_by` | `BIGINT` | NULL | Người thực hiện thay đổi trạng thái. |
| `old_status` | `VARCHAR(30)` | NULL | Trạng thái trước khi thay đổi. |
| `new_status` | `VARCHAR(30)` | `NOT NULL` | Trạng thái sau khi thay đổi. |
| `note` | `TEXT` | NULL | Ghi chú bổ sung. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
FOREIGN KEY(changed_by) REFERENCES users(id),
INDEX ix_order_history(shop_order_id,created_at)
```

### 6.5. `order_cancel_requests`

**Công dụng:** Yêu cầu hủy đơn và kết quả xét duyệt.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_id` | `BIGINT` | `NOT NULL` | Đơn hàng theo shop liên quan. |
| `requested_by` | `BIGINT` | `NOT NULL` | Người gửi yêu cầu. |
| `reviewed_by` | `BIGINT` | NULL | Người xét duyệt. |
| `reason` | `TEXT` | `NOT NULL` | Lý do yêu cầu hoặc giao dịch. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái yêu cầu: PENDING, APPROVED, REJECTED, CANCELLED. |
| `response_note` | `TEXT` | NULL | Ghi chú phản hồi của người xét duyệt. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `reviewed_at` | `DATETIME(6)` | NULL | Thời điểm xét duyệt yêu cầu. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
FOREIGN KEY(requested_by) REFERENCES users(id),
FOREIGN KEY(reviewed_by) REFERENCES users(id),
CHECK(status IN ('PENDING','APPROVED','REJECTED','CANCELLED'))
```


## 7. Thanh toán

### 7.1. `payments`

**Công dụng:** Các lần giao dịch thanh toán của đơn hàng tổng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `order_id` | `BIGINT` | `NOT NULL` | Đơn hàng tổng liên quan. |
| `transaction_code` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã giao dịch nội bộ duy nhất. |
| `provider_transaction_id` | `VARCHAR(255)` | NULL | Mã giao dịch do nhà cung cấp thanh toán trả về. |
| `provider` | `VARCHAR(50)` | `NOT NULL DEFAULT 'INTERNAL'` | Tên hoặc mã nhà cung cấp thanh toán. |
| `method` | `VARCHAR(30)` | `NOT NULL` | Phương thức thanh toán của giao dịch. |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền của giao dịch. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái giao dịch: PENDING, SUCCESS, FAILED, CANCELLED, PARTIALLY_REFUNDED, REFUNDED. |
| `paid_at` | `DATETIME(6)` | NULL | Thời điểm thanh toán hoặc chi trả thành công. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(order_id) REFERENCES orders(id),
UNIQUE(provider,provider_transaction_id),
INDEX ix_payment_order(order_id,status),
CHECK(amount>=0),
CHECK(status IN ('PENDING','SUCCESS','FAILED','CANCELLED','PARTIALLY_REFUNDED','REFUNDED'))
```

### 7.2. `payment_sessions`

**Công dụng:** Phiên checkout online gắn với giao dịch thanh toán và thời hạn.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `payment_id` | `BIGINT` | `NOT NULL` | Giao dịch thanh toán liên quan. |
| `session_code` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã phiên thanh toán duy nhất. |
| `checkout_url` | `TEXT` | NULL | Đường dẫn đến trang thanh toán. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm hết hạn. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(payment_id) REFERENCES payments(id),
INDEX ix_payment_session_expiry(status,expires_at)
```

### 7.3. `refunds`

**Công dụng:** Giao dịch hoàn tiền cho đơn hàng shop từ một khoản thanh toán.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `payment_id` | `BIGINT` | `NOT NULL` | Giao dịch thanh toán liên quan. |
| `shop_order_id` | `BIGINT` | `NOT NULL` | Đơn hàng theo shop liên quan. |
| `refund_code` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã hoàn tiền nội bộ duy nhất. |
| `provider_refund_id` | `VARCHAR(255)` | NULL | Mã hoàn tiền do nhà cung cấp trả về. |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền của giao dịch. |
| `reason` | `TEXT` | NULL | Lý do yêu cầu hoặc giao dịch. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `refunded_at` | `DATETIME(6)` | NULL | Thời điểm hoàn tiền. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(payment_id) REFERENCES payments(id),
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
CHECK(amount>0)
```

### 7.4. `seller_payouts`

**Công dụng:** Chi trả doanh thu cho cửa hàng; lưu snapshot tài khoản ngân hàng nhận tiền.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_id` | `BIGINT` | `NOT NULL UNIQUE` | Đơn hàng theo shop liên quan. |
| `bank_account_id` | `BIGINT` | `NOT NULL` | Tài khoản ngân hàng nhận chi trả. |
| `payout_code` | `VARCHAR(100)` | `NOT NULL UNIQUE` | Mã giao dịch chi trả cho người bán. |
| `bank_name` | `VARCHAR(150)` | `NOT NULL` | Tên ngân hàng. |
| `account_number` | `VARCHAR(64)` | `NOT NULL` | Số tài khoản ngân hàng (chuỗi để giữ số 0 đầu). |
| `account_holder` | `VARCHAR(255)` | `NOT NULL` | Tên chủ tài khoản ngân hàng. |
| `amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền của giao dịch. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `transaction_reference` | `VARCHAR(255)` | NULL | Mã tham chiếu giao dịch chi trả bên ngoài. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `paid_at` | `DATETIME(6)` | NULL | Thời điểm thanh toán hoặc chi trả thành công. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
FOREIGN KEY(bank_account_id) REFERENCES shop_bank_accounts(id),
CHECK(amount>=0)
```

**Lưu ý nghiệp vụ:** Tên ngân hàng, số tài khoản và chủ tài khoản là snapshot khi chi trả.


## 8. Vận chuyển và địa chỉ

### 8.1. `addresses`

**Công dụng:** Sổ địa chỉ nhận hàng, tối đa một địa chỉ mặc định mỗi người.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `receiver_name` | `VARCHAR(255)` | `NOT NULL` | Họ tên người nhận hàng. |
| `receiver_phone` | `VARCHAR(20)` | `NOT NULL` | Số điện thoại người nhận hàng. |
| `province` | `VARCHAR(100)` | `NOT NULL` | Tỉnh hoặc thành phố. |
| `district` | `VARCHAR(100)` | NULL | Quận hoặc huyện (có thể NULL). |
| `ward` | `VARCHAR(100)` | `NOT NULL` | Phường hoặc xã. |
| `address_detail` | `VARCHAR(500)` | `NOT NULL` | Địa chỉ chi tiết như số nhà, đường. |
| `is_default` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Đánh dấu bản ghi mặc định. |
| `default_user_id` | `BIGINT` | `GENERATED ALWAYS AS (CASE WHEN is_default=1 THEN user_id ELSE NULL END) STORED UNIQUE` | Cột sinh tự động: user_id nếu là địa chỉ mặc định, nếu không là NULL; UNIQUE giới hạn một địa chỉ mặc định. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id)
```

### 8.2. `shipping_providers`

**Công dụng:** Danh mục đơn vị vận chuyển.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `code` | `VARCHAR(50)` | `NOT NULL UNIQUE` | Mã định danh nghiệp vụ. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `tracking_url` | `VARCHAR(500)` | NULL | Đường dẫn tra cứu vận chuyển. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |

### 8.3. `shipments`

**Công dụng:** Vận đơn của đơn hàng shop, tối đa một vận đơn mỗi shop order theo schema hiện tại.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_order_id` | `BIGINT` | `NOT NULL UNIQUE` | Đơn hàng theo shop liên quan. |
| `provider_id` | `BIGINT` | `NOT NULL` | Đơn vị vận chuyển. |
| `tracking_number` | `VARCHAR(100)` | NULL | Mã vận đơn dùng theo dõi giao hàng. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'PENDING'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `shipping_fee` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Phí vận chuyển. |
| `shipped_at` | `DATETIME(6)` | NULL | Thời điểm gửi hàng. |
| `delivered_at` | `DATETIME(6)` | NULL | Thời điểm giao hàng. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
FOREIGN KEY(provider_id) REFERENCES shipping_providers(id),
UNIQUE(provider_id,tracking_number),
CHECK(shipping_fee>=0)
```

### 8.4. `shipment_tracking`

**Công dụng:** Lịch sử các sự kiện vận chuyển theo vận đơn.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shipment_id` | `BIGINT` | `NOT NULL` | Vận đơn liên quan. |
| `status` | `VARCHAR(30)` | `NOT NULL` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `location` | `VARCHAR(255)` | NULL | Vị trí ghi nhận sự kiện vận chuyển. |
| `description` | `TEXT` | NULL | Nội dung mô tả. |
| `event_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm sự kiện vận chuyển thực tế xảy ra. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shipment_id) REFERENCES shipments(id),
INDEX ix_tracking_history(shipment_id,event_at)
```


## 9. Khuyến mãi

### 9.1. `vouchers`

**Công dụng:** Cấu hình mã giảm giá của shop hoặc sàn (shop_id NULL).

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_id` | `BIGINT` | NULL | Cửa hàng liên quan. |
| `code` | `VARCHAR(50)` | `NOT NULL UNIQUE` | Mã định danh nghiệp vụ. |
| `name` | `VARCHAR(255)` | `NOT NULL` | Tên hiển thị của bản ghi. |
| `voucher_type` | `VARCHAR(30)` | `NOT NULL` | Loại voucher theo nghiệp vụ; schema không giới hạn danh sách giá trị. |
| `discount_type` | `VARCHAR(30)` | `NOT NULL` | Kiểu giảm giá FIXED (số tiền) hoặc PERCENT (phần trăm). |
| `discount_value` | `DECIMAL(15,2)` | `NOT NULL` | Giá trị giảm theo discount_type. |
| `max_discount` | `DECIMAL(15,2)` | NULL | Mức giảm tối đa nếu có. |
| `min_order_value` | `DECIMAL(15,2)` | `NOT NULL DEFAULT 0` | Giá trị đơn tối thiểu để áp dụng voucher. |
| `usage_limit` | `INT` | NULL | Giới hạn tổng lượt sử dụng; NULL nghĩa là không đặt giới hạn tại cột này. |
| `per_user_limit` | `INT` | `NOT NULL DEFAULT 1` | Giới hạn số lượt sử dụng mỗi người. |
| `start_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm bắt đầu hiệu lực hoặc hiển thị. |
| `end_at` | `DATETIME(6)` | `NOT NULL` | Thời điểm kết thúc hiệu lực hoặc hiển thị. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_id) REFERENCES shops(id),
INDEX ix_voucher_active(status,start_at,end_at),
CHECK(discount_type IN ('FIXED','PERCENT')),
CHECK(discount_value>0 AND (discount_type<>'PERCENT' OR discount_value<=100)),
CHECK(max_discount IS NULL OR max_discount>=0),
CHECK(min_order_value>=0 AND per_user_limit>0),
CHECK(usage_limit IS NULL OR usage_limit>0),
CHECK(end_at>start_at)
```

### 9.2. `voucher_usages`

**Công dụng:** Ghi nhận lượt sử dụng voucher theo người mua và phạm vi đơn hàng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `voucher_id` | `BIGINT` | `NOT NULL` | Voucher liên quan. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `order_id` | `BIGINT` | `NOT NULL` | Đơn hàng tổng liên quan. |
| `shop_order_id` | `BIGINT` | NULL | Đơn hàng theo shop liên quan. |
| `discount_amount` | `DECIMAL(15,2)` | `NOT NULL` | Số tiền giảm giá thực tế. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'APPLIED'` | Trạng thái sử dụng voucher, mặc định APPLIED. |
| `used_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm sử dụng. |
| `scope_id` | `BIGINT` | `GENERATED ALWAYS AS (COALESCE(shop_order_id,0)) STORED` | Cột sinh tự động bằng shop_order_id hoặc 0 nếu NULL; dùng chống ghi trùng lượt áp dụng theo phạm vi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(voucher_id) REFERENCES vouchers(id),
FOREIGN KEY(user_id) REFERENCES users(id),
FOREIGN KEY(order_id) REFERENCES orders(id),
FOREIGN KEY(shop_order_id) REFERENCES shop_orders(id),
UNIQUE(voucher_id,order_id,scope_id),
INDEX ix_voucher_user(voucher_id,user_id,status),
CHECK(discount_amount>=0)
```

### 9.3. `voucher_products`

**Công dụng:** Liên kết voucher với sản phẩm được áp dụng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `voucher_id` | `BIGINT` | `NOT NULL` | Voucher liên quan. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
PRIMARY KEY(voucher_id,product_id),
FOREIGN KEY(voucher_id) REFERENCES vouchers(id),
FOREIGN KEY(product_id) REFERENCES products(id)
```


## 10. Đánh giá

### 10.1. `reviews`

**Công dụng:** Đánh giá gắn với chi tiết đơn hàng, tối đa một đánh giá mỗi chi tiết.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `order_item_id` | `BIGINT` | `NOT NULL UNIQUE` | Chi tiết đơn hàng liên quan. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `rating` | `TINYINT` | `NOT NULL` | Điểm đánh giá từ 1 đến 5. |
| `comment` | `TEXT` | NULL | Nội dung đánh giá của người mua. |
| `seller_reply` | `TEXT` | NULL | Nội dung phản hồi của người bán. |
| `replied_at` | `DATETIME(6)` | NULL | Thời điểm người bán phản hồi. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'VISIBLE'` | Trạng thái hiển thị đánh giá, mặc định VISIBLE. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(order_item_id) REFERENCES order_items(id),
FOREIGN KEY(user_id) REFERENCES users(id),
CHECK(rating BETWEEN 1 AND 5)
```

**Lưu ý nghiệp vụ:** Service phải kiểm tra người đánh giá là người mua và đơn đã giao.

### 10.2. `review_media`

**Công dụng:** Ảnh hoặc video đính kèm đánh giá.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `review_id` | `BIGINT` | `NOT NULL` | Đánh giá chứa tài nguyên. |
| `media_type` | `VARCHAR(20)` | `NOT NULL` | Loại tài nguyên đính kèm, IMAGE hoặc VIDEO. |
| `media_url` | `VARCHAR(500)` | `NOT NULL` | URL tài nguyên đính kèm. |
| `cloudinary_public_id` | `VARCHAR(255)` | `NOT NULL` | Mã tài nguyên Cloudinary để quản lý ảnh/video. |
| `sort_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(review_id) REFERENCES reviews(id),
CHECK(media_type IN ('IMAGE','VIDEO'))
```


## 11. Chat và thông báo

### 11.1. `conversations`

**Công dụng:** Cuộc trò chuyện giữa một khách hàng và một cửa hàng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `shop_id` | `BIGINT` | `NOT NULL` | Cửa hàng liên quan. |
| `customer_id` | `BIGINT` | `NOT NULL` | Khách hàng tham gia cuộc trò chuyện. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(shop_id) REFERENCES shops(id),
FOREIGN KEY(customer_id) REFERENCES users(id),
UNIQUE(shop_id,customer_id)
```

### 11.2. `conversation_members`

**Công dụng:** Thành viên cuộc trò chuyện và mốc đã đọc.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `conversation_id` | `BIGINT` | `NOT NULL` | Cuộc trò chuyện liên quan. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `last_read_at` | `DATETIME(6)` | NULL | Mốc thời gian đọc tin nhắn gần nhất của thành viên. |
| `joined_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tham gia cuộc trò chuyện. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
PRIMARY KEY(conversation_id,user_id),
FOREIGN KEY(conversation_id) REFERENCES conversations(id),
FOREIGN KEY(user_id) REFERENCES users(id)
```

### 11.3. `messages`

**Công dụng:** Lưu tin nhắn lâu dài để kết hợp truyền realtime qua WebSocket.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `conversation_id` | `BIGINT` | `NOT NULL` | Cuộc trò chuyện liên quan. |
| `sender_id` | `BIGINT` | `NOT NULL` | Người gửi tin nhắn. |
| `content` | `TEXT` | NULL | Nội dung văn bản. |
| `message_type` | `VARCHAR(30)` | `NOT NULL DEFAULT 'TEXT'` | Loại tin nhắn, mặc định TEXT. |
| `media_url` | `VARCHAR(500)` | NULL | URL tài nguyên đính kèm. |
| `media_public_id` | `VARCHAR(255)` | NULL | Mã tài nguyên đính kèm trên Cloudinary. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(conversation_id,sender_id) REFERENCES conversation_members(conversation_id,user_id),
INDEX ix_messages_conversation(conversation_id,created_at,id),
CHECK(content IS NOT NULL OR media_url IS NOT NULL)
```

**Lưu ý nghiệp vụ:** FK ghép (conversation_id, sender_id) yêu cầu người gửi là thành viên cuộc trò chuyện.

### 11.4. `notifications`

**Công dụng:** Thông báo của người dùng, có trạng thái đọc và đường dẫn đích.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tiêu đề hiển thị. |
| `content` | `TEXT` | NULL | Nội dung văn bản. |
| `type` | `VARCHAR(50)` | `NOT NULL` | Loại thông báo nghiệp vụ. |
| `target_url` | `VARCHAR(500)` | NULL | Đường dẫn đích khi người dùng nhấn vào. |
| `is_read` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | Thông báo đã được đọc hay chưa. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |
| `read_at` | `DATETIME(6)` | NULL | Thời điểm đọc thông báo. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
INDEX ix_notifications_user(user_id,is_read,created_at)
```


## 12. Tiện ích và quản trị

### 12.1. `wishlists`

**Công dụng:** Danh sách sản phẩm yêu thích của người dùng.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
PRIMARY KEY(user_id,product_id),
FOREIGN KEY(user_id) REFERENCES users(id),
FOREIGN KEY(product_id) REFERENCES products(id)
```

### 12.2. `product_views`

**Công dụng:** Lưu lần xem gần nhất và số lượt xem theo cặp người dùng–sản phẩm, không lưu từng sự kiện riêng biệt.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | `NOT NULL` | Người dùng liên quan. |
| `product_id` | `BIGINT` | `NOT NULL` | Sản phẩm liên quan. |
| `viewed_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm xem sản phẩm gần nhất. |
| `view_count` | `BIGINT` | `NOT NULL DEFAULT 1` | Tổng số lần xem của người dùng đối với sản phẩm. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
FOREIGN KEY(product_id) REFERENCES products(id),
UNIQUE(user_id,product_id),
INDEX ix_views_user(user_id,viewed_at),
CHECK(view_count>0)
```

### 12.3. `audit_logs`

**Công dụng:** Nhật ký thao tác và dữ liệu trước/sau thay đổi phục vụ kiểm tra hệ thống.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `user_id` | `BIGINT` | NULL | Người dùng liên quan. |
| `action` | `VARCHAR(100)` | `NOT NULL` | Tên hoặc mã thao tác được ghi nhật ký. |
| `entity_type` | `VARCHAR(100)` | `NOT NULL` | Loại đối tượng bị tác động. |
| `entity_id` | `BIGINT` | NULL | Mã đối tượng bị tác động; không có FK cố định vì có thể thuộc nhiều bảng. |
| `old_data` | `JSON` | NULL | Dữ liệu trước thay đổi dưới dạng JSON. |
| `new_data` | `JSON` | NULL | Dữ liệu sau thay đổi dưới dạng JSON. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(user_id) REFERENCES users(id),
INDEX ix_audit_entity(entity_type,entity_id,created_at)
```

### 12.4. `banners`

**Công dụng:** Quản lý banner quảng cáo, thứ tự và thời gian hiển thị.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tiêu đề hiển thị. |
| `image_url` | `VARCHAR(500)` | `NOT NULL` | URL hình ảnh. |
| `image_public_id` | `VARCHAR(255)` | `NOT NULL` | Mã tài nguyên ảnh trên Cloudinary. |
| `target_url` | `VARCHAR(500)` | NULL | Đường dẫn đích khi người dùng nhấn vào. |
| `sort_order` | `INT` | `NOT NULL DEFAULT 0` | Thứ tự hiển thị. |
| `start_at` | `DATETIME(6)` | NULL | Thời điểm bắt đầu hiệu lực hoặc hiển thị. |
| `end_at` | `DATETIME(6)` | NULL | Thời điểm kết thúc hiệu lực hoặc hiển thị. |
| `status` | `VARCHAR(30)` | `NOT NULL DEFAULT 'ACTIVE'` | Trạng thái nghiệp vụ của bản ghi; schema không quy định tập giá trị bằng CHECK. |
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | Thời điểm tạo bản ghi. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
CHECK(start_at IS NULL OR end_at IS NULL OR end_at>start_at)
```

### 12.5. `system_settings`

**Công dụng:** Lưu cấu hình hệ thống theo cặp khóa–giá trị.

| Cột | Kiểu dữ liệu | Ràng buộc / mặc định | Công dụng |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Mã định danh duy nhất của bản ghi. |
| `setting_key` | `VARCHAR(150)` | `NOT NULL UNIQUE` | Khóa cấu hình duy nhất. |
| `setting_value` | `TEXT` | `NOT NULL` | Giá trị cấu hình dạng văn bản. |
| `description` | `VARCHAR(500)` | NULL | Nội dung mô tả. |
| `updated_by` | `BIGINT` | NULL | Người cập nhật cấu hình. |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)` | Thời điểm cập nhật bản ghi gần nhất. |

**Ràng buộc và chỉ mục cấp bảng:**

```sql
FOREIGN KEY(updated_by) REFERENCES users(id)
```

## 13. Quy tắc triển khai tại Spring Boot Service

- Kiểm tra quyền sở hữu shop và vai trò; ngăn danh mục tạo vòng lặp.
- Kiểm tra tổ hợp thuộc tính SKU không trùng, mỗi sản phẩm có ít nhất một SKU theo nghiệp vụ.
- Cập nhật tồn kho và giữ hàng trong cùng transaction; sử dụng khóa hoặc optimistic locking.
- Kiểm tra tổng tiền giữa các bảng, trạng thái đơn hàng, thanh toán, hoàn tiền và giới hạn hoàn tiền.
- Kiểm tra điều kiện voucher, giới hạn lượt sử dụng và phạm vi áp dụng.
- Kiểm tra quyền đánh giá, trạng thái giao hàng, tài khoản ngân hàng thuộc shop và quyền tham gia chat.
- Không lưu mật khẩu thô, token thô, bí mật thanh toán hoặc dữ liệu nhạy cảm trong audit log.
- Vai trò CUSTOMER, SELLER, ADMIN cần được seed riêng; file SQL chỉ chứa cấu trúc.

**Phạm vi kiểm tra:** 48 bảng, 390 cột được trích trực tiếp từ SQL. Tài liệu chưa phải kết quả kiểm thử MySQL thực tế.
