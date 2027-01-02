# UTECommerce

UTECommerce là sàn thương mại điện tử hỗ trợ nhiều cửa hàng. Khách hàng có thể đặt sản phẩm từ nhiều shop trong một lần thanh toán và theo dõi từng kiện hàng riêng. Người bán quản lý sản phẩm, tồn kho và đơn hàng. Nhân viên vận hành và quản trị viên duyệt nội dung, theo dõi giao hàng và xử lý yêu cầu hủy.

Ứng dụng dùng Java 21, Spring Boot, Spring Data JPA, MySQL, Spring Security và JWT. Giao diện dùng Thymeleaf, Bootstrap 5 và JavaScript. Tính năng trò chuyện sử dụng WebSocket.

## Chạy cục bộ

Chuẩn bị JDK 21 và MySQL 8. Kiểm tra `mvn -version` để bảo đảm Maven dùng JDK 21. Có thể dùng Maven Wrapper nếu máy chưa cài Maven.

1. Tạo tệp `.env` ở thư mục chứa `pom.xml` theo mẫu [.env.example](.env.example). Điền thông tin kết nối MySQL và đặt `JWT_SECRET` dài ít nhất 32 byte UTF-8. Giữ `.env` trên máy cá nhân.
2. Với cơ sở dữ liệu phát triển **trống**, chạy [utecommerce.sql](database/utecommerce.sql) rồi [seed.sql](database/seed.sql). Nếu đã có dữ liệu, bỏ qua hai tệp này và chỉ áp dụng các bản cập nhật còn thiếu trong [database/migrations](database/migrations) theo thứ tự 001, 002, 003.
3. Để thử giao hàng, chọn đúng cơ sở dữ liệu phát triển và chạy `database/seed-shipping-providers.sql` để thêm các đơn vị vận chuyển. Có thể nạp thêm [dữ liệu mẫu](#du-lieu-mau) để thử mua hàng.
4. Chạy lệnh phù hợp từ thư mục gốc của dự án.

   | Môi trường | Lệnh |
   |---|---|
   | Windows PowerShell | `.\mvnw.cmd spring-boot:run` |
   | Linux hoặc macOS | `./mvnw spring-boot:run` |
   | Máy đã cài Maven | `mvn spring-boot:run` |

5. Mở [trang chủ](http://localhost:8081/) hoặc [đăng nhập](http://localhost:8081/login). Tài khoản thử nghiệm được tạo trong `database/seed.sql`. Chỉ dùng các tài khoản này trên máy phát triển.

Nếu khởi động báo `Could not resolve placeholder 'JWT_SECRET'`, kiểm tra thư mục làm việc có cả `pom.xml` và `.env`. Với tệp `.env` cũ chỉ có thông tin MySQL, bổ sung các biến còn thiếu theo `.env.example` và giữ nguyên các giá trị đã có. Có thể dùng `openssl rand -hex 32` để tạo khóa riêng một lần cho môi trường mới. Giữ khóa ổn định giữa các lần chạy. Có thể để trống `MAIL_USERNAME` và `MAIL_PASSWORD` khi chỉ xem sản phẩm. Cần điền tài khoản và mật khẩu ứng dụng SMTP để gửi mã OTP.

<a id="du-lieu-mau"></a>
### Dữ liệu mẫu cho MySQL cục bộ

Chỉ dùng cho môi trường phát triển. Nếu đã có schema hiện hành và các tài khoản gốc từ [seed.sql](database/seed.sql), hãy mở một kết nối MySQL mới tại thư mục dự án và chạy lần lượt hai tệp sau. Sau đó có thể nạp thêm [seed Manager](database/seed-manager-shop.sql) để thử các trạng thái cửa hàng. Không chạy lại schema. Có thể mở từng tệp trong MySQL Workbench và chạy toàn bộ nội dung.

```sql
USE utecommerce;
SOURCE database/seed-demo.sql
SOURCE database/seed-payment-voucher.sql
```

[Seed demo](database/seed-demo.sql) cần quyền tạo bảng tạm, tạo, gọi và xóa procedure. Script tạo `load_ute_demo_v1`, nạp dữ liệu trong một giao dịch rồi xóa procedure. Nếu đã có đơn `UTE-DEMO-001`, script bỏ qua toàn bộ lần nạp tiếp theo để giữ các thay đổi khi demo. Nếu thiếu tài khoản gốc hoặc trùng khóa khác, giao dịch sẽ rollback. [Seed voucher](database/seed-payment-voucher.sql) giữ nguyên các mã đã có.

Trên bản cài mới sau khi nạp dữ liệu mẫu, có 3 shop, 13 danh mục, 24 sản phẩm công khai, 1 sản phẩm chờ duyệt, 35 SKU, 8 đơn hàng, 9 đánh giá và 4 hội thoại. Ảnh dùng liên kết HTTPS của DummyJSON, cần Internet để hiển thị. Giá, nội dung đánh giá và lịch sử giao dịch chỉ dùng để thử nghiệm.

| Tài khoản mẫu | Có thể thử ngay |
|---|---|
| `customer@utecommerce.local` | Mở [đơn hàng](http://localhost:8081/account/orders), tìm `UTE-DEMO-001` để đánh giá iPhone 13 Pro và đèn bàn Mộc An. Giỏ trống trước khi nạp sẽ có sẵn ba shop để thử checkout với mã `UTE10`. |
| `seller@utecommerce.local` | Mở [tin nhắn](http://localhost:8081/manage#messages) hoặc [đánh giá](http://localhost:8081/manage#shopReviews) của shop mặc định. |
| `moc@utecommerce.local`, `may@utecommerce.local` | Kiểm tra quyền riêng của shop Mộc Gia Dụng và Mây Studio. |
| `linh@utecommerce.local` | Xem lịch sử mua hàng và chat của khách hàng thứ hai. |
| `manager@utecommerce.local` | Mở [Trung tâm vận hành](http://localhost:8081/manager). |
| `admin@utecommerce.local` | Mở [duyệt sản phẩm](http://localhost:8081/manage#review) để duyệt ốp lưng MagSafe. |

Tài khoản mẫu mới dùng chung mật khẩu phát triển ban đầu của `seed.sql`. Script giữ nguyên mật khẩu của các tài khoản đã có.

## Cấu trúc mã nguồn

Mã Java nằm trong `src/main/java/com/ute/utecommerce`. Điểm khởi động là `UtecommerceApplication`.

| Package | Trách nhiệm |
|---|---|
| `config` | Khai báo endpoint WebSocket và cấu hình broker STOMP. |
| `filter` | `JwtAuthenticationFilter` đọc Bearer token và thiết lập xác thực cho mỗi yêu cầu HTTP. |
| `security` | `SecurityConfig` phân quyền API, `JwtTokenProvider` ký và xác minh JWT, `WebSocketAuthInterceptor` bảo vệ phiên và kênh STOMP. |
| `controller`, `dto` | Tiếp nhận yêu cầu MVC, REST, STOMP và xác định dữ liệu trao đổi. |
| `service` | Xử lý nghiệp vụ. `TokenService` quản lý phiên, xoay refresh token và kiểm tra quyền hiện tại. |
| `repository`, `entity`, `constant` | Truy vấn, ánh xạ JPA và định nghĩa trạng thái nghiệp vụ. |

## Quản trị, thống kê và thông báo

- Admin quản lý tài khoản, phân quyền, hoa hồng và nhật ký. Tại `/admin/orders`, chọn **Thanh toán** hoặc **Đối soát Casso** để tra giao dịch theo trang.
- Dashboard theo vai trò nằm tại `/admin`, `/manage#dashboard` và `/manager`.
- Thông báo dùng chung kết nối WebSocket STOMP với chat. Xem lịch sử tại `/account/notifications`.

## Đơn hàng và vận chuyển

| Vai trò | Đường dẫn | Thao tác |
|---|---|---|
| Seller | `/manage#orders`, `/manage#cancellations` | Xác nhận, chuẩn bị, bàn giao và duyệt hủy đơn của shop |
| Manager, Admin | `/manager/orders`, `/manager/shipments`, `/manager/cancellations` | Xem đơn tổng, theo dõi, giao lại, xác nhận giao, thu COD và xử lý yêu cầu hủy |
| Customer | `/account/orders`, `/account/orders/{id}` | Theo dõi, hủy, xác nhận đã nhận và đánh giá từng shop |

Seller xác nhận đơn COD khi còn chờ thu, đơn VietQR khi đã thanh toán. Manager xác nhận giao hàng và thu COD riêng. Khách có thể hoàn thành từng đơn shop đã giao và thanh toán đủ dù các shop khác đang xử lý.

## Vận hành sàn và mở cửa hàng

| Trang | Vai trò | Cách sử dụng |
|---|---|---|
| `/seller/register` | CUSTOMER | Nộp, theo dõi, sửa và gửi lại hồ sơ bị từ chối. |
| `/manage#shopProfile` | SELLER | Xem tình trạng và chỉnh sửa thông tin cửa hàng của mình. |
| `/manager` | MANAGER, ADMIN | Theo dõi thống kê, duyệt cửa hàng và sản phẩm, kiểm duyệt đánh giá và xem nhật ký. |
| `/shops/{slug}` | Mọi người | Xem sản phẩm được phép bán, tìm kiếm, lọc và liên hệ cửa hàng. |

## Giao diện UTECommerce

Một số màn hình dùng chung mẫu HTML và thay đổi theo đường dẫn, tham số hoặc vai trò. Mở [trang chủ](http://localhost:8081/) sau khi chạy ứng dụng.

| Khu vực | Đường dẫn | Cách sử dụng |
|---|---|---|
| Cửa hàng | `/`, `/products`, `/products/{id}`, `/promotions` | Tìm bằng `?q=...`, xem danh mục bằng `?categoryId=...` và chọn SKU bằng `?variant=...` ở trang chi tiết. Trang khuyến mãi lấy các SKU có giá bán thấp hơn giá gốc. |
| Thông tin | `/about`, `/contact` | Có thể đặt `SUPPORT_EMAIL` trong `.env` để mở thư soạn sẵn trong ứng dụng email. Nếu chưa đặt, người dùng có thể sao chép nội dung. |
| Xác thực | `/login`, `/register`, `/verify`, `/forgot-password`, `/reset-password` | Dùng API xác thực hiện có. Đăng ký và khôi phục mật khẩu cần cấu hình SMTP để nhận OTP. |
| Mua sắm | `/account/wishlist`, `/cart`, `/checkout`, `/order-success` | Khách lưu trên trình duyệt. CUSTOMER lưu giỏ hàng theo SKU và yêu thích theo sản phẩm trong MySQL. Các dòng hợp lệ được đồng bộ khi đăng nhập. |
| Tài khoản | `/account`, `/account/addresses`, `/account/orders`, `/account/orders/{id}`, `/account/notifications` | Chỉnh hồ sơ, đổi mật khẩu. CUSTOMER có thể quản lý địa chỉ và tra cứu đơn. Cả bốn vai trò xem và đánh dấu thông báo đã đọc. |
| Người bán | `/manage#products`, `/manage#inventory` | Thêm và sửa sản phẩm trong hộp thoại, quản lý SKU và kho của shop. Thống kê kho tính trên trang kết quả hiện tại. |
| Quản lý danh mục | `/manage#categories`, `/manage#brands`, `/manage#attributes`, `/manage#review` | ADMIN quản lý danh mục, thương hiệu, thuộc tính và xét duyệt sản phẩm. |
| Quản trị sàn | `/admin`, `/admin/orders`, `/admin/orders/{id}`, `/admin/users`, `/admin/promotions`, `/admin/reviews`, `/admin/chat`, `/admin/reports`, `/admin/commissions`, `/admin/audit-logs`, `/admin/banners` | Quản lý người dùng, nội dung, hoa hồng và báo cáo. Chat chỉ hiển thị các cuộc hội thoại mà quản trị viên là thành viên. |

**Giỏ hàng và yêu thích** dùng JWT hiện có với `/api/customer/cart` và `/api/customer/wishlist`. Thêm cùng SKU sẽ cộng số lượng. Khi đồng bộ, hệ thống lấy số lớn hơn giữa giỏ khách và giỏ tài khoản để có thể gửi lại an toàn. Dòng không đủ hàng vẫn hiển thị và có thể xóa. Trước khi vào checkout, khách cần đăng nhập và chọn dòng hợp lệ. Phiên theo tài khoản lưu các `cartItemId` đã chọn và tạm giữ yêu cầu đặt hàng cho đến khi biết kết quả.

**Checkout và đơn hàng** dùng giá và tồn từ MySQL. Mỗi shop có đơn con, ghi chú, phí STANDARD (mặc định 30.000 VND/shop, cấu hình qua `CHECKOUT_STANDARD_FEE`) và lịch sử riêng. Khi đặt, hệ thống trừ kho và chỉ xóa các dòng đã mua. Có thể gửi lại cùng khóa nếu mất phản hồi.

**Thanh toán và voucher** hỗ trợ thu COD theo từng shop hoặc chuyển khoản VietQR một lần cho cả đơn khi có đủ cấu hình Casso. QR chưa thanh toán hết hạn sẽ hủy đơn chờ và hoàn kho, hoàn lượt. Dùng `/manage#vouchers` cho ADMIN, `/manage#shopVouchers` cho SELLER. Checkout hỗ trợ một mã mỗi shop và một mã toàn sàn.

Các trang tải dữ liệu qua `/api/account`, `/api/customer/**`, `/api/admin/console/**` và các API sản phẩm bên dưới. Spring Security kiểm tra quyền ở API. Đường dẫn HTML chỉ trả về giao diện ban đầu.

### Đánh giá và tin nhắn khách hàng

- **Đánh giá sản phẩm** từ `/account/orders` hoặc `/account/orders/{id}` khi đơn con của shop đã `COMPLETED`. Xem điểm và nhận xét tại `/products/{id}`. Người bán quản lý phản hồi tại `/manage#shopReviews`.
- **Trò chuyện** qua nút **Chat ngay** trên trang sản phẩm, `/account/messages` và `/manage#messages`. Mặc định chỉ cho phép cùng origin. `WS_ALLOWED_ORIGINS` là tùy chọn.
- **Ảnh Cloudinary** dùng chung cho đánh giá, chat, banner trang chủ và hồ sơ cửa hàng. Có thể demo văn bản khi chưa cấu hình. Dùng hai hồ sơ trình duyệt độc lập với một CUSTOMER và một chủ shop SELLER.

Đánh giá và chat dùng schema hiện có. Vai trò MANAGER được bổ sung qua migration 003. [Dữ liệu mẫu](#du-lieu-mau) có sẵn đơn hoàn thành để đánh giá và hội thoại để thử chat.

### Cấu trúc Thymeleaf

Các trang khách hàng nằm trực tiếp trong [templates](src/main/resources/templates). Tên tệp và URL được ánh xạ trong [CatalogPages](src/main/java/com/ute/utecommerce/controller/CatalogPages.java).

- `cart.html`, `checkout.html`, `order-success.html` và `favorites.html` lần lượt phục vụ `/cart`, `/checkout`, `/order-success` và `/account/wishlist`.
- `admin/dashboard.html` dùng cho nhóm trang `/admin`. `admin/manage.html` dùng cho `/manage` của người bán và quản trị viên.
- `fragments/header.html` và `fragments/footer.html` chứa đầu và cuối trang. `fragments/cards.html`, `fragments/account.html` và `fragments/shopping.html` chứa các thành phần dùng chung cho sản phẩm, tài khoản và mua sắm.

## Sản phẩm và tồn kho

| Trang | Người sử dụng | Chức năng |
|---|---|---|
| [Danh sách sản phẩm](http://localhost:8081/products) | Khách | Tìm theo tên sản phẩm, cửa hàng, thương hiệu hoặc SKU. Lọc danh mục và danh mục con, thương hiệu, khoảng giá, tình trạng còn hàng. Sắp xếp và phân trang. |
| `/products/{id}` | Khách | Xem ảnh, thông số và mô tả. Đổi biến thể để xem giá và số lượng khả dụng. |
| [Quản lý](http://localhost:8081/manage) | SELLER | Tạo, sửa, ngừng bán hoặc xóa mềm sản phẩm của shop. Quản lý biến thể, nhập xuất và xem lịch sử kho. |
| [Quản lý](http://localhost:8081/manage) | ADMIN | Quản lý danh mục nhiều cấp và thương hiệu. Tạo thuộc tính, thêm giá trị, duyệt hoặc từ chối sản phẩm. |

### Đưa sản phẩm lên sàn

1. Quản trị viên tạo danh mục đang hoạt động. Có thể thêm thương hiệu và các thuộc tính, chẳng hạn “Màu sắc” với hai giá trị “Đen” và “Trắng”.
2. Người bán chọn **Sản phẩm → Thêm sản phẩm**. Mỗi sản phẩm cần ít nhất một SKU hoạt động. Sản phẩm không có phân loại dùng một SKU không chọn thuộc tính. Mỗi tổ hợp chỉ xuất hiện một lần. Giá bán không âm, giá gốc nếu có phải từ giá bán trở lên.
3. Ảnh dùng URL HTTPS. Ảnh đầu tiên là ảnh chính, tối đa 12 ảnh. Có thể gắn ảnh riêng từng SKU. Hệ thống lưu liên kết, không tải tệp lên Cloudinary. Ảnh liên kết ngoài chưa có ID Cloudinary được đánh dấu bằng tiền tố `external:` trong `product_images.public_id`.
4. Chọn **Lưu nháp** hoặc **Gửi duyệt**. Manager hoặc quản trị viên khác chủ shop mở **Duyệt sản phẩm → Chi tiết** để duyệt hoặc ghi lý do từ chối. Người bán xem lý do trong màn sửa, chỉnh nội dung và gửi lại.
5. Trang công khai chỉ hiện sản phẩm ACTIVE, APPROVED, chưa xóa, có SKU hoạt động, thuộc shop và cây danh mục đang hoạt động. Nếu có thương hiệu thì thương hiệu cũng phải hoạt động. Sửa nội dung sẽ chuyển sản phẩm về PENDING. Chỉ điều chỉnh kho thì giữ kết quả duyệt.

### Quy tắc kho

- Số lượng khả dụng bằng tồn kho trừ số lượng đang giữ. Tồn đầu kỳ lớn hơn 0 sinh giao dịch INITIAL. Mọi lần nhập hoặc xuất sau đó đi qua **Tồn kho → Điều chỉnh** và tạo giao dịch ADJUSTMENT kèm người thực hiện, số lượng trước và sau, ghi chú và thời điểm.
- Mỗi lần điều chỉnh dùng phiên bản hiện tại của SKU. Nếu có xung đột, tải lại dữ liệu trước khi thử lại. Không thể xuất quá lượng khả dụng, ngừng bán biến thể đang giữ hàng hoặc xóa sản phẩm đang giữ hàng.
- SKU đã lưu được chuyển sang ngừng bán khi không dùng nữa để bảo toàn lịch sử. Xóa sản phẩm sẽ ẩn sản phẩm và SKU khỏi danh sách quản lý, kho và trang công khai, đồng thời giữ các bản ghi trong CSDL. Danh mục hoặc thương hiệu đang được tham chiếu có thể tạm ẩn.

### API

Các đường dẫn dưới đây có tiền tố `/api`. Phần quản lý yêu cầu `Authorization: Bearer <accessToken>`. Gửi nội dung JSON. Chỉ số trang bắt đầu từ 0. Kết quả phân trang gồm `items`, `totalElements`, `totalPages`.

| Phương thức và đường dẫn | Dữ liệu |
|---|---|
| GET `/catalog/options`, GET `/admin/catalog/options` | Danh mục, thương hiệu và thuộc tính. Bản quản trị gồm cả mục đã ẩn. |
| GET `/catalog/products`, GET `/catalog/products/{id}` | Danh sách nhận `q`, `categoryId`, `brandId`, `minPrice`, `maxPrice`, `inStock`, `discounted`, `sort` (newest, priceAsc, priceDesc), `page`. Giá và tồn kho tính trên các SKU khớp. |
| GET, POST `/seller/products`, GET, PUT, DELETE `/seller/products/{id}` | [Cấu trúc sản phẩm](src/main/java/com/ute/utecommerce/dto/Products.java). PUT gửi đầy đủ sản phẩm, ảnh, thông số, tất cả SKU cũ có ID và giá trị `updatedAt` vừa đọc. Chỉ gửi `initialStock` cho SKU mới. |
| GET `/seller/inventory`, GET `/seller/inventory/{variantId}/history` | Kho tìm theo `q`. Cả hai hỗ trợ `page`, 20 dòng mỗi trang. |
| POST `/seller/inventory/{variantId}/adjust` | Gửi `{"delta":-2,"note":"Kiểm kê","version":1}` với version lấy từ danh sách kho. Dùng số nguyên dương để nhập, âm để xuất. |
| POST `/admin/categories`, `/admin/brands`. PUT, DELETE thêm `/{id}` | [Cấu trúc danh mục và thương hiệu](src/main/java/com/ute/utecommerce/dto/Taxonomy.java). Danh mục có thể có parentId. |
| POST `/admin/attributes`, POST `/admin/attributes/{id}/values` | Tạo thuộc tính bằng name và code. Thêm giá trị bằng value. |
| GET `/admin/products`, GET `/admin/products/{id}`, PUT `/admin/products/{id}/approval` | Danh sách sản phẩm đã gửi duyệt. Quyết định gồm approvalStatus (APPROVED hoặc REJECTED), updatedAt và reason khi từ chối. |

## Kiểm thử

Giao diện Thymeleaf dùng CSS Bootstrap có sẵn và [Be Vietnam Pro](src/main/resources/static/css/be-vietnam-pro/LICENSE) từ Fontsource 5.3.1. Ảnh bìa, phông chữ và biểu tượng dùng tài nguyên cục bộ. Ứng dụng không tạo sản phẩm mẫu khi khởi động.

| Phạm vi | Lệnh |
|---|---|
| Kiểm thử Java với H2 ở chế độ tương thích MySQL | `.\mvnw.cmd clean test` trên Windows hoặc `./mvnw clean test` trên Linux và macOS |
| Kiểm thử JavaScript với Node.js 24 | `node --test src/test/js/*.test.mjs` |

Nếu dùng Maven đã cài, chạy `mvn clean test` hoặc `mvn clean package` để kiểm thử và đóng gói JAR trong `target/`.

Các bài kiểm thử bao gồm phân quyền, giao diện, danh mục, tồn kho, giỏ hàng, đặt và hủy đơn, thanh toán, voucher và hoàn kho khi phiên thanh toán hết hạn. Kiểm tra riêng với MySQL và môi trường Casso thử nghiệm trước khi đưa vào vận hành.
