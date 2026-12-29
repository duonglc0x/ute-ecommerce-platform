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

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:checkout;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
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
}
