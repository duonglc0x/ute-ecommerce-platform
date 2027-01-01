package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Accounts;
import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.dto.CustomerAccount.AddressInput;
import com.ute.utecommerce.dto.Shopping;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.RoleRepository;
import com.ute.utecommerce.service.PaymentService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:workflow;MODE=MySQL;NON_KEYWORDS=VALUE,KEY",
        "payment.bank-bin=970415", "payment.bank-account-no=000000000000", "payment.bank-account-name=TEST",
        "payment.casso-checksum-key=workflow-test", "payment.expiry-delay-ms=600000"})
@AutoConfigureMockMvc
abstract class WorkflowFixture {
    static final String CUSTOMER = "/api/customer", SELLER = "/api/seller", MANAGER = "/api/manager";
    static final Map<String,String> REASON = Map.of("reason", "Đặt nhầm sản phẩm");
    static final Map<String,String> RESPONSE = Map.of("responseNote", "Đã kiểm tra yêu cầu");
    static final Map<String,String> UPDATE = Map.of("location", "Thủ Đức", "description", "Đến điểm trung chuyển");
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String TEST_HASH = new BCryptPasswordEncoder(4).encode(PASSWORD);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate sql;
    @Autowired RoleRepository roles;
    @Autowired PaymentService payments;

    User buyer, manager, sellerA, sellerB, other, admin;
    ProductVariant variantA, variantB;
    private final Map<Long,String> sessions = new HashMap<>();
    private String platformVoucher, shopVoucher;
    private long addressId;
    long providerId;
    Result order;
    Parcel a, b;

    record Parcel(long id, long itemId, long variantId, long shopId, User seller, int amount) {
        String sellerUrl() { return SELLER + "/orders/" + id; }
        String customerUrl() { return CUSTOMER + "/shop-orders/" + id; }
        Map<String,Integer> cash() { return Map.of("amount", amount); }
    }

    private User account(String role) {
        var user = new User();
        user.setEmail(UUID.randomUUID() + "@example.org");
        user.setFullName("Test " + role);
        user.setPasswordHash(TEST_HASH);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        em.persist(user);
        var grant = new UserRole();
        grant.setUser(user);
        grant.setRole(roles.findByName(role).orElseGet(() -> {
            var r = new Role();
            r.setName(role);
            return roles.save(r);
        }));
        em.persist(grant);
        return user;
    }

    private ProductVariant product(User seller, String name, int price) {
        var shop = new Shop();
        shop.setOwner(seller);
        shop.setSlug(UUID.randomUUID().toString());
        shop.setName("Shop " + name);
        shop.setStatus(ShopStatus.ACTIVE);
        em.persist(shop);
        var category = new Category();
        category.setName("Áo");
        category.setSlug(UUID.randomUUID().toString());
        em.persist(category);
        var product = new Product();
        product.setName(name);
        product.setShop(shop);
        product.setCategory(category);
        product.setSlug(UUID.randomUUID().toString());
        product.setStatus(ProductStatus.ACTIVE);
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        em.persist(product);
        var variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSku(UUID.randomUUID().toString());
        variant.setPrice(BigDecimal.valueOf(price));
        variant.setStockQuantity(5);
        variant.setReservedQuantity(1);
        em.persist(variant);
        return variant;
    }

    private String voucher(Shop shop) {
        var v = new Voucher();
        v.setCode("WF" + UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT));
        v.setName(v.getCode());
        v.setShop(shop);
        v.setVoucherType(shop == null ? "PLATFORM" : "SHOP");
        v.setDiscountType(DiscountType.PERCENT);
        v.setDiscountValue(BigDecimal.TEN);
        v.setStartAt(LocalDateTime.of(2020,1,1,0,0));
        v.setEndAt(LocalDateTime.of(2100,1,1,0,0));
        em.persist(v);
        return v.getCode();
    }

    @BeforeEach
    void setUp() throws Exception {
        tx.executeWithoutResult(t -> {
            buyer = account("CUSTOMER");
            other = account("CUSTOMER");
            sellerA = account("SELLER");
            sellerB = account("SELLER");
            manager = account("MANAGER");
            admin = account("ADMIN");
            variantA = product(sellerA, "Áo xanh", 100000);
            variantB = product(sellerB, "Áo đỏ", 300000);
            platformVoucher = voucher(null);
            shopVoucher = voucher(variantA.getProduct().getShop());
            var provider = new ShippingProvider();
            provider.setName("UTE Express");
            provider.setCode(UUID.randomUUID().toString());
            em.persist(provider);
            providerId = provider.getId();
        });
        for (var user : List.of(buyer, other, sellerA, sellerB, manager, admin)) {
            var login = mvc.perform(post("/api/auth/login").contentType("application/json")
                    .content(json.writeValueAsBytes(new Accounts.Login(user.getEmail(),PASSWORD))));
            sessions.put(user.getId(), "Bearer " + read(login, Accounts.Tokens.class).accessToken());
        }
        var address = new AddressInput("Minh","0901234567","HCM",null,"Phường 1","15 Đường A",true);
        addressId = read(send(buyer, CUSTOMER + "/addresses", address),
                com.ute.utecommerce.dto.CustomerAccount.AddressView.class).id();
    }

    private <T> T read(ResultActions call, Class<T> type) throws Exception {
        var response = call.andExpect(status().isOk()).andReturn().getResponse();
        return json.readValue(response.getContentAsByteArray(), type);
    }

    String bearer(User user) { return sessions.get(user.getId()); }

    ResultActions fetch(User user, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer(user)));
    }

    ResultActions send(User user, String url, Object input) throws Exception {
        return mvc.perform(post(url).header("Authorization", bearer(user))
                .contentType("application/json").content(json.writeValueAsBytes(input)));
    }

    void done(User user, String url, Object input) throws Exception {
        send(user, url, input).andExpect(status().isNoContent());
    }

    int attempt(User user, String url, Object input) throws Exception {
        return send(user, url, input).andReturn().getResponse().getStatus();
    }

    private long add(ProductVariant variant, int qty) throws Exception {
        var input = new Shopping.AddCartItemRequest(variant.getId(), BigDecimal.valueOf(qty));
        var cart = read(send(buyer, CUSTOMER + "/cart/items", input), Shopping.CartResponse.class);
        return cart.shops().stream().flatMap(s -> s.items().stream())
                .filter(i -> i.variantId().equals(variant.getId())).findFirst().orElseThrow().cartItemId();
    }

    void place(String method) throws Exception {
        var ids = List.of(add(variantA, 2), add(variantB, 1));
        var choices = List.of(new Choice(variantA.getProduct().getShop().getId(), "STANDARD", "Gọi trước", shopVoucher));
        var draft = new Request(ids, addressId, method, choices, null, platformVoucher);
        var preview = read(send(buyer, CUSTOMER + "/checkout/preview", draft), Preview.class);
        var body = new Request(ids, addressId, method, choices, preview.quote(), platformVoucher);
        var response = mvc.perform(post(CUSTOMER + "/orders").header("Authorization", bearer(buyer))
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                .content(json.writeValueAsBytes(body))).andExpect(status().isCreated()).andReturn().getResponse();
        order = json.readValue(response.getContentAsByteArray(), Result.class);
        assertThat(order.totalAmount()).isEqualByComparingTo("492000");
        a = parcel(variantA, 192000);
        b = parcel(variantB, 300000);
    }

    private Parcel parcel(ProductVariant variant, int amount) {
        var shop = variant.getProduct().getShop();
        long id = number("select id from shop_orders where order_id=? and shop_id=?", order.orderId(), shop.getId());
        long item = number("select id from order_items where shop_order_id=?", id);
        return new Parcel(id, item, variant.getId(), shop.getId(), shop.getOwner(), amount);
    }

    String customerOrder() { return CUSTOMER + "/orders/" + order.orderId(); }

    String cod(Parcel p) { return MANAGER + "/orders/" + order.orderId() + "/parcels/" + p.id() + "/cod"; }

    Map<String,Object> handoff() { return Map.of("providerId", providerId, "note", "Hàng dễ vỡ"); }

    void prepare(Parcel p) throws Exception {
        done(p.seller(), p.sellerUrl() + "/confirm", Map.of());
        done(p.seller(), p.sellerUrl() + "/prepare", Map.of());
    }

    String ship(Parcel p) throws Exception {
        prepare(p);
        done(p.seller(), p.sellerUrl() + "/ship", handoff());
        return MANAGER + "/shipments/" + number("select id from shipments where shop_order_id=?", p.id());
    }

    void deliver(Parcel p) throws Exception {
        var shipment = ship(p);
        done(manager, shipment + "/out-for-delivery", Map.of());
        done(manager, shipment + "/deliver", Map.of());
    }

    long number(String query, Object... params) { return sql.queryForObject(query, Long.class, params); }

    String value(String query, Object... params) { return sql.queryForObject(query, String.class, params); }

    String state(Parcel p) { return value("select status from shop_orders where id=?", p.id()); }

    void assertStock(Parcel p, int expected, int movements) {
        assertThat(number("select stock_quantity from product_variants where id=?", p.variantId())).isEqualTo(expected);
        assertThat(number("select count(*) from inventory_transactions where variant_id=? and order_item_id=?",
                p.variantId(), p.itemId())).isEqualTo(movements);
        assertThat(number("select sum(quantity_delta) from inventory_transactions where variant_id=?", p.variantId()))
                .isEqualTo(expected - 5);
    }

    void assertPayment(String status, int due, int collected) throws Exception {
        fetch(buyer, customerOrder() + "/payment").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.amount").value(due))
                .andExpect(jsonPath("$.collected").value(collected))
                .andExpect(jsonPath("$.transactions.length()").value(1));
        assertThat(value("select payment_status from orders where id=?", order.orderId())).isEqualTo(status);
    }

    int callback() throws Exception {
        // A local fixture in Casso's canonical key order. No external payment or network request.
        var payload = "{\"data\":{\"accountNumber\":\"000000000000\",\"amount\":" + order.totalAmount().intValueExact()
                + ",\"description\":\"Thanh toan " + order.paymentCode() + "\",\"id\":" + order.orderId() + "},\"error\":0}";
        var mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("workflow-test".getBytes(UTF_8), mac.getAlgorithm()));
        var t = System.currentTimeMillis();
        var signature = HexFormat.of().formatHex(mac.doFinal((t + "." + payload).getBytes(UTF_8)));
        return mvc.perform(post("/api/payment/casso/webhook").contentType("application/json")
                .content(payload).header("X-Casso-Signature", "t=" + t + ",v1=" + signature))
                .andReturn().getResponse().getStatus();
    }

    static List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> { start.await(5,TimeUnit.SECONDS); return first.call(); });
            var two = pool.submit(() -> { start.await(5,TimeUnit.SECONDS); return second.call(); });
            return List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
        }
    }
}
