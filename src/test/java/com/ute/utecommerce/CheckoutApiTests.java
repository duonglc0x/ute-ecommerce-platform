package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.dto.CustomerAccount.AddressInput;
import com.ute.utecommerce.dto.Shopping.AddCartItemRequest;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import com.ute.utecommerce.service.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:checkout;MODE=MySQL;NON_KEYWORDS=VALUE,KEY",
        "payment.bank-bin=970415", "payment.bank-account-no=000000000000", "payment.bank-account-name=TEST",
        "payment.casso-checksum-key=local-test", "payment.expiry-delay-ms=600000"})
@AutoConfigureMockMvc
class CheckoutApiTests {
    private static final String PREVIEW = "/api/customer/checkout/preview";
    private static final String ORDERS = "/api/customer/orders";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate sql;
    @Autowired CartService carts;
    @Autowired CustomerAccountService accounts;
    @Autowired CheckoutService checkout;
    @Autowired OrderService orders;
    @Autowired PaymentRepository payments;
    @Autowired PaymentService paymentService;
    @Autowired ProductVariantRepository variants;
    private Long buyer, other, address, first, second, third;
    private ProductVariant red, blue, bag;

    private static String key() { return UUID.randomUUID().toString(); }

    private User customer() {
        var u = new User();
        u.setFullName("Buyer");
        u.setPasswordHash("unused");
        u.setEmail(key() + "@example.org");
        em.persist(u);
        return u;
    }

    private Product product() {
        var shop = new Shop();
        shop.setOwner(customer());
        shop.setSlug(key());
        shop.setName("Shop");
        shop.setStatus(ShopStatus.ACTIVE);
        em.persist(shop);
        var category = new Category();
        category.setName("Clothes");
        category.setSlug(key());
        em.persist(category);
        var p = new Product();
        p.setShop(shop);
        p.setCategory(category);
        p.setSlug(key());
        p.setName("Original");
        p.setStatus(ProductStatus.ACTIVE);
        p.setApprovalStatus(ApprovalStatus.APPROVED);
        em.persist(p);
        return p;
    }

    private ProductVariant sku(Product product, int price) {
        var v = new ProductVariant();
        v.setProduct(product);
        v.setSku(key());
        v.setPrice(BigDecimal.valueOf(price));
        v.setStockQuantity(5);
        v.setReservedQuantity(2);
        em.persist(v);
        return v;
    }

    private Long add(Long actor, ProductVariant sku, int qty) {
        var cart = carts.add(actor, new AddCartItemRequest(sku.getId(), BigDecimal.valueOf(qty)));
        return cart.shops().stream().flatMap(g -> g.items().stream())
                .filter(i -> i.variantId().equals(sku.getId())).findFirst().orElseThrow().cartItemId();
    }

    private Long address(Long actor) {
        return accounts.saveAddress(actor, null,
                new AddressInput("An","0901234567","HCM",null,"Ward","Street",true)).id();
    }

    @BeforeEach
    void setup() {
        tx.executeWithoutResult(t -> {
            buyer = customer().getId();
            other = customer().getId();
            var shirt = product();
            red = sku(shirt,100000);
            blue = sku(shirt,200000);
            bag = sku(product(),300000);
        });
        first = add(buyer,red,2);
        second = add(buyer,blue,1);
        third = add(buyer,bag,1);
        address = address(buyer);
    }

    private RequestPostProcessor actor(Long id) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id,null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    private Request draft(Long... ids) {
        return new Request(List.of(ids),null,null,null,null);
    }

    private Request confirmed(Long actor, Long... ids) {
        var preview = checkout.preview(actor,draft(ids));
        return new Request(List.of(ids),preview.address().id(),"COD",null,preview.quote());
    }

    private ResultActions preview(Long actor, Request body) throws Exception {
        return mvc.perform(post(PREVIEW).with(actor(actor)).contentType("application/json")
                .content(mapper.writeValueAsBytes(body)));
    }

    private ResultActions place(String key, String body) throws Exception {
        return mvc.perform(post(ORDERS).with(actor(buyer)).header("Idempotency-Key",key)
                .contentType("application/json").content(body));
    }

    @Test
    void suspensionBlocksAQuotedCartAndKeepsTheOrderHistoryAndStockIntact() throws Exception {
        var ready = confirmed(buyer, first);
        var shop = red.getProduct().getShop();
        tx.executeWithoutResult(t -> em.find(Shop.class, shop.getId()).setStatus(ShopStatus.SUSPENDED));
        preview(buyer, draft(first)).andExpect(status().isConflict());
        place(key(), mapper.writeValueAsString(ready)).andExpect(status().isConflict());
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(accounts.history(buyer,null,"",0).items()).isEmpty();
        preview(buyer,draft(third)).andExpect(status().isOk());
    }

    @Test
    void previewComputesOnlySelectedItemsWithoutWrites() throws Exception {
        preview(buyer,draft(first)).andExpect(status().isOk()).andExpect(jsonPath("$.address.id").value(address))
                .andExpect(jsonPath("$.subtotal").value(200000)).andExpect(jsonPath("$.shippingFee").value(30000));
        preview(buyer,draft(second,first)).andExpect(jsonPath("$.shops.length()").value(1))
                .andExpect(jsonPath("$.totalAmount").value(430000));
        preview(buyer,draft(first,second,third)).andExpect(jsonPath("$.shops.length()").value(2))
                .andExpect(jsonPath("$.subtotal").value(700000)).andExpect(jsonPath("$.totalAmount").value(760000));
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(carts.get(buyer).totalQuantity()).isEqualTo(4);
        assertThat(accounts.history(buyer,null,"",0).items()).isEmpty();
    }

    @Test
    void rejectsInvalidSelectionsAndForeignAddresses() throws Exception {
        preview(buyer,draft()).andExpect(status().isBadRequest());
        preview(buyer,draft(first,first)).andExpect(status().isBadRequest());
        preview(other,draft(first)).andExpect(status().isNotFound());
        var foreign = add(other,bag,1);
        preview(other,draft(foreign)).andExpect(jsonPath("$.canPlaceOrder").value(false));
        preview(other,new Request(List.of(foreign),address,"COD",null,null)).andExpect(status().isNotFound());
        preview(buyer,draft(first,foreign)).andExpect(status().isNotFound());
        preview(buyer,new Request(List.of(first),null,"COD",List.of(new Choice(123L,"EXPRESS","")),null))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createsSnapshotsCodTimelineAndExactMovements() throws Exception {
        var request = confirmed(buyer,first,third);
        String body = mapper.writeValueAsString(request);
        body = body.substring(0,body.length()-1) + ",\"userId\":0,\"unitPrice\":1,\"shippingFee\":0,"
                + "\"totalAmount\":1,\"paymentStatus\":\"SUCCESS\",\"orderStatus\":\"COMPLETED\"}";
        String key = key();
        var response = place(key,body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(560000)).andReturn().getResponse();
        var result = mapper.readValue(response.getContentAsByteArray(),Result.class);
        Long id = result.orderId();
        place(key,body).andExpect(status().isOk()).andExpect(jsonPath("$.orderId").value(id));
        place(key,mapper.writeValueAsString(draft(second))).andExpect(status().isConflict());
        assertThat(count("select count(*) from notifications where type='ORDER_CREATED' and user_id=?",buyer)).isOne();
        assertThat(count("""
                select count(*) from notifications n join shop_orders so on so.shop_order_code=n.content
                join shops s on s.id=so.shop_id where s.owner_id=n.user_id and so.order_id=? and n.type='ORDER_CREATED'
                """,id)).isEqualTo(2);
        accounts.deleteAddress(buyer,address);
        sql.update("update product_variants set price=1 where id=?",red.getId());
        sql.update("update products set name='Changed' where id=?",red.getProduct().getId());
        mvc.perform(get(ORDERS+"/"+id).with(actor(other))).andExpect(status().isNotFound());
        var detail = accounts.detail(buyer,id);
        assertThat(detail.delivery().receiverName()).isEqualTo("An");
        assertThat(detail.paymentStatus()).isEqualTo("PENDING");
        assertThat(detail.shops()).hasSize(2).allSatisfy(s -> {
            assertThat(s.status()).isEqualTo(ShopOrderStatus.PENDING);
            assertThat(s.history()).singleElement().satisfies(h -> {
                assertThat(h.oldStatus()).isNull();
                assertThat(h.newStatus()).isEqualTo("PENDING");
            });
            assertThat(s.items()).singleElement().satisfies(i -> assertThat(i.productName()).isEqualTo("Original"));
        });
        assertThat(detail.shops().getFirst().items().getFirst().unitPrice()).isEqualByComparingTo("100000");
        assertThat(detail.shops().stream().map(s -> s.totalAmount()).reduce(BigDecimal.ZERO,BigDecimal::add))
                .isEqualByComparingTo(detail.totalAmount());
        assertThat(payments.findByOrder_IdOrderByCreatedAtDescIdDesc(id)).singleElement().satisfies(p -> {
            assertThat(p.getMethod()).isEqualTo("COD");
            assertThat(p.getProvider()).isEqualTo("INTERNAL");
            assertThat(p.getAmount()).isEqualByComparingTo("560000");
            assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(p.getPaidAt()).isNull();
        });
        var stock = variants.findById(red.getId()).orElseThrow();
        assertThat(stock.getStockQuantity()).isEqualTo(3);
        assertThat(stock.getReservedQuantity()).isEqualTo(2);
        assertThat(sql.queryForObject("""
                select count(*) from inventory_transactions where variant_id=? and transaction_type='SALE'
                  and order_item_id is not null and quantity_delta=-2 and stock_before=5 and stock_after=3
                """,Integer.class,red.getId())).isOne();
        assertThat(carts.get(buyer).shops().getFirst().items().getFirst().cartItemId()).isEqualTo(second);
        assertThat(carts.get(buyer).totalQuantity()).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings={"stock","sku","product","shop","price","quantity","address"})
    void rejectsChangedCheckoutWithoutPartialWrites(String change) throws Exception {
        var body = mapper.writeValueAsString(confirmed(buyer,first,third));
        switch (change) {
            case "stock" -> sql.update("update product_variants set stock_quantity=2 where id=?",bag.getId());
            case "sku" -> sql.update("update product_variants set status='INACTIVE' where id=?",bag.getId());
            case "shop" -> sql.update("update shops set status='SUSPENDED' where id=?",bag.getProduct().getShop().getId());
            case "product" -> sql.update("update products set status='INACTIVE' where id=?",bag.getProduct().getId());
            case "price" -> sql.update("update product_variants set price=1 where id=?",bag.getId());
            case "quantity" -> sql.update("update cart_items set quantity=2 where id=?",third);
            case "address" -> sql.update("update addresses set ward='Updated' where id=?",address);
        }
        place(key(),body).andExpect(status().isConflict());
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(accounts.history(buyer,null,"",0).items()).isEmpty();
        assertThat(carts.get(buyer).totalQuantity()).isGreaterThanOrEqualTo(4);
    }

    @Test
    void rejectsUnsupportedPaymentMissingQuoteInvalidKeysAndNonCustomers() throws Exception {
        var input = confirmed(buyer,first);
        String body = mapper.writeValueAsString(input);
        place(key(),body.replace("COD","QR")).andExpect(status().isBadRequest());
        place(key(),mapper.writeValueAsString(draft(first))).andExpect(status().isBadRequest());
        place("invalid",body).andExpect(status().isBadRequest());
        mvc.perform(post(ORDERS).with(actor(buyer)).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
        for (String path : List.of(PREVIEW,ORDERS)) {
            mvc.perform(post(path)).andExpect(status().isUnauthorized());
            mvc.perform(post(path).with(user("seller").roles("SELLER"))).andExpect(status().isForbidden());
        }
    }

    @Test
    void paymentFailureRollsBackLinesStockHistoryAndCart() {
        var request = confirmed(buyer,first,third);
        // Isolated H2 context only. Fail after both shop orders have already been flushed.
        sql.execute("alter table payments add constraint test_fail_cod check (amount <> 560000 or id <= "
                + sql.queryForObject("select coalesce(max(id),0) from payments",Long.class) + ")");
        try {
            assertThatThrownBy(() -> orders.createOrder(buyer,request,key()))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        } finally {
            sql.execute("alter table payments drop constraint test_fail_cod");
        }
        assertThat(accounts.history(buyer,null,"",0).items()).isEmpty();
        assertThat(carts.get(buyer).totalQuantity()).isEqualTo(4);
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(sql.queryForObject("select count(*) from inventory_transactions where created_by=?",Integer.class,buyer)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings={"replay","tabs","last","reverse"})
    void concurrentOrders(String scenario) throws Exception {
        boolean same = scenario.equals("replay") || scenario.equals("tabs");
        if (scenario.equals("last")) {
            sql.update("update product_variants set stock_quantity=4 where id=?",red.getId());
        }
        var one = confirmed(buyer,first,second);
        Long customer = same ? buyer : other;
        if (!same) address(other);
        var two = same ? one : confirmed(other,add(other,blue,1),add(other,red,1));
        String k = key();
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> placeTogether(gate,buyer,one,k));
            var b = pool.submit(() -> placeTogether(gate,customer,two,scenario.equals("replay") ? k : key()));
            var results = List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
            switch (scenario) {
                case "replay" -> assertThat(results).containsExactlyInAnyOrder(200,201);
                case "tabs" -> assertThat(results).containsExactlyInAnyOrder(201,404);
                case "last" -> assertThat(results).containsExactlyInAnyOrder(201,409);
                case "reverse" -> assertThat(results).containsExactly(201,201);
            }
        }
    }

    private int placeTogether(CyclicBarrier barrier, Long actor, Request body, String key) throws Exception {
        barrier.await(5,TimeUnit.SECONDS);
        try {
            return orders.createOrder(actor,body,key).replayed() ? 200 : 201;
        } catch (ResponseStatusException e) {
            return e.getStatusCode().value();
        }
    }

    private String voucher(Long shopId, Integer limit) {
        String code = "TEST" + key().substring(0,8).toUpperCase(Locale.ROOT);
        sql.update("""
            insert into vouchers(shop_id,code,name,voucher_type,discount_type,discount_value,min_order_value,
              usage_limit,per_user_limit,start_at,end_at,status)
            values (?,?,?,?,'PERCENT',10,0,?,1,?,?,'ACTIVE')
            """,shopId,code,code,shopId == null ? "PLATFORM" : "SHOP",limit,
                java.time.LocalDateTime.of(2020,1,1,0,0), java.time.LocalDateTime.of(2100,1,1,0,0));
        return code;
    }

    private Request priced(Long actor, String method, List<Long> ids, String platform, List<Choice> choices) {
        var preview = checkout.preview(actor,new Request(ids,null,method,choices,null,platform));
        return new Request(ids,preview.address().id(),method,choices,preview.quote(),platform);
    }

    private int count(String query, Object... params) {
        return sql.queryForObject(query,Integer.class,params);
    }

    @Test
    void stackedDiscountsCommissionAndPartialCod() throws Exception {
        var shopId = red.getProduct().getShop().getId();
        String shop = voucher(shopId, null), platform = voucher(null,null);
        sql.update("insert into commission_configs(shop_id,rate,effective_from,created_at) values (?,10,'2020-01-01',CURRENT_TIMESTAMP)",shopId);
        var choices = List.of(new Choice(shopId,"STANDARD","note"," " + shop.toLowerCase(Locale.ROOT) + " "));
        var request = priced(buyer,"COD",List.of(first,third),platform,choices);
        assertThat(request.quote()).isNotEqualTo(confirmed(buyer,first,third).quote());
        assertThat(count("select count(*) from voucher_usages where user_id=?",buyer)).isZero();
        String attempt = key();
        var result = orders.createOrder(buyer,request,attempt);
        assertThat(result.totalAmount()).isEqualByComparingTo("492000");
        assertThat(orders.createOrder(buyer,request,attempt).replayed()).isTrue();
        assertThat(count("select count(*) from voucher_usages where order_id=?",result.orderId())).isEqualTo(2);
        assertThat(count("""
            select count(*) from shop_orders where order_id=? and shop_id=? and shop_discount=20000
              and platform_discount=18000 and commission_amount=18000 and seller_revenue=162000
            """,result.orderId(),shopId)).isOne();
        var parcels = sql.queryForList("select id from shop_orders where order_id=? order by total_amount",Long.class,result.orderId());
        String base = "/api/admin/orders/" + result.orderId() + "/parcels/";
        var admin = authentication(UsernamePasswordAuthenticationToken.authenticated(other,null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        String url = base + parcels.getFirst() + "/cod";
        var cash = "{\"amount\":192000}";
        mvc.perform(post(url).with(actor(buyer)).contentType("application/json").content(cash)).andExpect(status().isForbidden());
        mvc.perform(post(url).with(admin).contentType("application/json").content(cash)).andExpect(status().isConflict());
        sql.update("update shop_orders set status='DELIVERED' where order_id=?",result.orderId());
        mvc.perform(post(url).with(admin).contentType("application/json").content(cash)).andExpect(status().isNoContent());
        mvc.perform(post(url).with(admin).contentType("application/json").content(cash)).andExpect(status().isConflict());
        var partial = paymentService.view(buyer,result.orderId(),null,false);
        assertThat(partial.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(partial.collected()).isEqualByComparingTo("192000");
        assertThat(partial.amount()).isEqualByComparingTo("492000");
        mvc.perform(post(base+parcels.getLast()+"/cod").with(admin).contentType("application/json")
                .content("{\"amount\":300000}")).andExpect(status().isNoContent());
        mvc.perform(get(ORDERS+"/"+result.orderId()+"/payment").with(actor(other))).andExpect(status().isNotFound());
        var paid = paymentService.view(buyer,result.orderId(),null,false);
        assertThat(paid.transactions()).hasSize(1);
        assertThat(paid.receipts()).hasSize(2);
        assertThat(paid.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paid.paidAt()).isNotNull();
        assertThat(accounts.detail(buyer,result.orderId()).paymentStatus()).isEqualTo("SUCCESS");
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(3);
    }

    @Test
    void cancelledParcelDoesNotRequireCod() throws Exception {
        var id = orders.createOrder(buyer,confirmed(buyer,first,third),key()).orderId();
        var parcels = sql.queryForList("select id from shop_orders where order_id=? order by total_amount",Long.class,id);
        var admin = authentication(UsernamePasswordAuthenticationToken.authenticated(other,null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        sql.update("update shop_orders set status='DELIVERED' where id=?",parcels.getFirst());
        mvc.perform(post("/api/admin/orders/"+id+"/parcels/"+parcels.getFirst()+"/cod").with(admin)
                .contentType("application/json").content("{\"amount\":230000}")).andExpect(status().isNoContent());
        tx.executeWithoutResult(t -> {
            sql.update("update shop_orders set status='CANCELLED' where id=?",parcels.getLast());
            paymentService.afterCodCancellation(id);
            paymentService.afterCodCancellation(id);
        });
        var paid = paymentService.view(buyer,id,null,false);
        assertThat(paid.amount()).isEqualByComparingTo("230000");
        assertThat(paid.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paid.receipts()).hasSize(1);
    }

    @Test
    void lastVoucherUnderContentionWithDifferentSkus() throws Exception {
        String code = voucher(null,1);
        address(other);
        var x = priced(buyer,"COD",List.of(first),code,null);
        var y = priced(other,"COD",List.of(add(other,blue,1)),code,null);
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> placeTogether(gate,buyer,x,key()));
            var b = pool.submit(() -> placeTogether(gate,other,y,key()));
            assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
        }
        assertThat(count("select count(*) from voucher_usages u join vouchers v on v.id=u.voucher_id where v.code=?",code)).isOne();
    }

    @Test
    void voucherRollsBackWhenPaymentFails() {
        String code = voucher(null,1);
        var body = priced(buyer,"COD",List.of(first),code,null);
        sql.execute("alter table payments add constraint test_discount_failure check(amount<>210000 or id<="
                + count("select coalesce(max(id),0) from payments") + ")");
        try {
            assertThatThrownBy(() -> orders.createOrder(buyer,body,key()))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        } finally {
            sql.execute("alter table payments drop constraint test_discount_failure");
        }
        assertThat(count("select count(*) from voucher_usages where user_id=?",buyer)).isZero();
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(carts.get(buyer).totalQuantity()).isEqualTo(4);
    }

    private int notifyBank(String code, int amount, long event, String account) throws Exception {
        var payload = "{\"data\":{\"accountNumber\":\"" + account + "\",\"amount\":" + amount
                + ",\"description\":\"Thanh toan " + code + "\",\"id\":" + event + "},\"error\":0}";
        var mac = javax.crypto.Mac.getInstance("HmacSHA512");
        mac.init(new javax.crypto.spec.SecretKeySpec("local-test".getBytes(),"HmacSHA512"));
        String t = Long.toString(System.currentTimeMillis());
        String sign = HexFormat.of().formatHex(mac.doFinal((t + "." + payload).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return mvc.perform(post("/api/payment/casso/webhook").contentType("application/json").content(payload)
                .header("X-Casso-Signature","t="+t+",v1="+sign)).andReturn().getResponse().getStatus();
    }

    @Test
    void signedQrCallbackChecksAccountAmountAndConcurrency() throws Exception {
        var request = priced(buyer,"VIETQR",List.of(first),voucher(null,1),null);
        var attempt = key();
        var order = orders.createOrder(buyer,request,attempt);
        String code = order.paymentCode();
        assertThat(orders.createOrder(buyer,request,attempt).paymentCode()).isEqualTo(code);
        var view = paymentService.view(buyer,null,code,true);
        assertThat(view.canPay()).isTrue();
        assertThat(view.qrUrl()).contains("amount=210000","addInfo="+code);
        mvc.perform(get("/api/customer/payments/"+code+"/qr").with(actor(other))).andExpect(status().isNotFound());
        mvc.perform(post("/api/payment/casso/webhook").contentType("application/json").content("{}")
                .header("X-Casso-Signature","t=123,v1="+"1".repeat(128))).andExpect(status().isUnauthorized());
        assertThat(notifyBank(code,209999,100,"000000000000")).isEqualTo(200);
        assertThat(notifyBank(code,210000,101,"123456789")).isEqualTo(200);
        assertThat(notifyBank("UTE"+"F".repeat(20),210000,102,"000000000000")).isEqualTo(200);
        assertThat(notifyBank(code,-210000,103,"000000000000")).isEqualTo(200);
        assertThat(paymentService.view(buyer,null,code,false).status()).isEqualTo(PaymentStatus.PENDING);
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> callback = () -> {
                gate.await(5,TimeUnit.SECONDS);
                return notifyBank(code,210000,104,"000000000000");
            };
            var a = pool.submit(callback);
            var b = pool.submit(callback);
            assertThat(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS))).containsExactly(200,200);
        }
        assertThat(notifyBank(code,210000,104,"000000000000")).isEqualTo(200);
        assertThat(notifyBank(code,210000,105,"000000000000")).isEqualTo(200);
        assertThat(count("select count(*) from casso_events where payment_code=? and outcome='SUCCESS'",code)).isOne();
        assertThat(count("select count(*) from notifications where type='PAYMENT_SUCCESS' and user_id=?",buyer)).isOne();
        assertThat(count("select count(*) from payment_sessions where session_code=? and status='SUCCESS'",code)).isOne();
        sql.update("update payment_sessions set expires_at='2001-01-01' where session_code=?",code);
        paymentService.expire(code);
        var paid = paymentService.view(buyer,null,code,true);
        assertThat(paid.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paid.qrUrl()).isNull();
        assertThat(paid.paidAt()).isNotNull();
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(3);
    }

    @Test
    void lateWebhookRacingExpiryRestoresInventoryAndVoucherOnce() throws Exception {
        var order = orders.createOrder(buyer,priced(buyer,"VIETQR",List.of(first,third),voucher(null,1),null),key());
        String code = order.paymentCode();
        sql.update("update payment_sessions set expires_at='2001-01-01' where session_code=?",code);
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> {
                gate.await(5,TimeUnit.SECONDS);
                paymentService.expire(code);
                return true;
            });
            var b = pool.submit(() -> {
                gate.await(5,TimeUnit.SECONDS);
                return notifyBank(code,510000,200,"000000000000");
            });
            assertThat(a.get(15,TimeUnit.SECONDS)).isTrue();
            assertThat(b.get(15,TimeUnit.SECONDS)).isEqualTo(200);
        }
        paymentService.expire(code);
        assertThat(count("select count(*) from casso_events where payment_code=? and outcome='LATE'",code)).isOne();
        assertThat(paymentService.view(buyer,null,code,true).status()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(count("select count(*) from voucher_usages where order_id=? and status='RELEASED'",order.orderId())).isOne();
        assertThat(count("select count(*) from shop_orders where order_id=? and status='CANCELLED'",order.orderId())).isEqualTo(2);
        assertThat(variants.findById(red.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(variants.findById(bag.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(count("select count(*) from inventory_transactions where variant_id=? and transaction_type='QR_EXPIRED'",red.getId())).isOne();
    }
}
