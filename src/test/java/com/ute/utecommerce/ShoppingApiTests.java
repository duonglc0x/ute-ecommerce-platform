package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Shopping.AddCartItemRequest;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.service.CartService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:shopping;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
@Transactional
class ShoppingApiTests {
    private static final String CART = "/api/customer/cart";
    private static final String ITEMS = CART + "/items";
    private static final String WISH = "/api/customer/wishlist";
    private static final String FIRST = "$.shops[0].items[0]";
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired CartService service;
    @Autowired TransactionTemplate transactions;
    private Long buyer, other;
    private Product product;
    private ProductVariant red, blue;

    private RequestPostProcessor actor(Long id) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    private User user(String name) {
        var user = new User();
        user.setEmail(name + "@example.test");
        user.setFullName(name);
        user.setPasswordHash("unused");
        em.persist(user);
        return user;
    }

    private ProductVariant sku(String code) {
        var v = new ProductVariant();
        v.setProduct(product);
        v.setSku(code);
        v.setPrice(new BigDecimal("10.25"));
        v.setOriginalPrice(BigDecimal.valueOf(12));
        v.setStockQuantity(7);
        v.setReservedQuantity(2);
        em.persist(v);
        return v;
    }

    @BeforeEach
    void setup() {
        transactions.executeWithoutResult(status -> {
            String suffix = java.util.UUID.randomUUID().toString();
            buyer = user("a" + suffix).getId();
            var seller = user("b" + suffix);
            other = seller.getId();
            var shop = new Shop();
            shop.setName("Store");
            shop.setSlug(suffix);
            shop.setOwner(seller);
            shop.setStatus(ShopStatus.ACTIVE);
            em.persist(shop);
            var category = new Category();
            category.setName("Shirts");
            category.setSlug(suffix);
            em.persist(category);
            product = new Product();
            product.setCategory(category);
            product.setShop(shop);
            product.setSlug(suffix);
            product.setName("Shirt");
            product.setStatus(ProductStatus.ACTIVE);
            product.setApprovalStatus(ApprovalStatus.APPROVED);
            em.persist(product);
            red = sku("red" + suffix);
            blue = sku("blue" + suffix);
        });
    }

    private String item(long id, String quantity) {
        return "{\"variantId\":" + id + ",\"quantity\":" + quantity + "}";
    }

    private ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post(path).with(actor(buyer)).contentType("application/json").content(body));
    }

    private ResultActions add(ProductVariant variant, int quantity) throws Exception {
        return send(ITEMS, item(variant.getId(), String.valueOf(quantity))).andExpect(status().isOk());
    }

    private long firstId() {
        return service.get(buyer).shops().getFirst().items().getFirst().cartItemId();
    }

    @Test
    void emptyThenAccumulatePerSkuAndUseCurrentPriceWithoutReserving() throws Exception {
        mvc.perform(get(CART).with(actor(buyer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.shops").isEmpty()).andExpect(jsonPath("$.totalQuantity").value(0));
        add(red, 1).andExpect(jsonPath(FIRST + ".availableStock").value(5));
        add(red, 2).andExpect(jsonPath(FIRST + ".quantity").value(3));
        add(blue, 1).andExpect(jsonPath("$.shops[0].items.length()").value(2))
                .andExpect(jsonPath("$.totalQuantity").value(4)).andExpect(jsonPath("$.subtotal").value(41.0));
        red.setPrice(BigDecimal.TEN);
        em.flush();
        em.clear();
        mvc.perform(get(CART).with(actor(buyer))).andExpect(jsonPath("$.subtotal").value(40.25));
        var stored = em.find(ProductVariant.class, red.getId());
        assertThat(stored.getStockQuantity()).isEqualTo(7);
        assertThat(stored.getReservedQuantity()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "null", "2147483648"})
    void rejectsInvalidQuantities(String quantity) throws Exception {
        send(ITEMS, item(red.getId(), quantity)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsFractionalIdsInsteadOfTruncatingToAnExistingSkuOrProduct() throws Exception {
        send(ITEMS, "{\"variantId\":" + red.getId() + ".3,\"quantity\":1}").andExpect(status().isBadRequest());
        send(WISH + "/merge", "{\"productIds\":[" + product.getId() + ".3]}").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMissingOrUnpublishedSkusAndHiddenCategoryTree() throws Exception {
        send(ITEMS, item(Long.MAX_VALUE,"1")).andExpect(status().isNotFound());
        product.setApprovalStatus(ApprovalStatus.PENDING);
        send(ITEMS, item(red.getId(),"1")).andExpect(status().isNotFound());
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        var parent = new Category();
        parent.setName("Hidden");
        parent.setSlug("hidden");
        parent.setStatus("INACTIVE");
        em.persist(parent);
        product.getCategory().setParent(parent);
        send(ITEMS, item(red.getId(),"1")).andExpect(status().isNotFound());
        mvc.perform(put(WISH + "/" + product.getId()).with(actor(buyer))).andExpect(status().isNotFound());
    }

    @Test
    void checksCumulativeAndUpdatedStockEvenForLargeQuantities() throws Exception {
        add(red, 4);
        send(ITEMS, item(red.getId(),"2")).andExpect(status().isConflict()).andExpect(jsonPath("$.message").exists());
        send(ITEMS, item(red.getId(),"2147483647")).andExpect(status().isConflict());
        String url = ITEMS + "/" + firstId();
        mvc.perform(put(url).with(actor(buyer)).contentType("application/json").content("{\"quantity\":6}"))
                .andExpect(status().isConflict());
        mvc.perform(put(url).with(actor(buyer)).contentType("application/json").content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(url).with(actor(buyer)).contentType("application/json").content("{\"quantity\":2,\"price\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subtotal").value(20.5));
    }

    @Test
    void cannotReadEditOrDeleteSomeoneElsesLine() throws Exception {
        add(red, 1);
        String url = ITEMS + "/" + firstId();
        mvc.perform(get(CART).with(actor(other))).andExpect(jsonPath("$.shops").isEmpty());
        mvc.perform(put(url).with(actor(other)).contentType("application/json").content("{\"quantity\":2}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(url).with(actor(other))).andExpect(status().isNotFound());
        mvc.perform(delete(CART).with(actor(other))).andExpect(status().isOk());
        assertThat(service.get(buyer).totalQuantity()).isOne();
    }

    @Test
    void keepsUnavailableLinesForRemovalAndExcludesThemFromSubtotal() throws Exception {
        add(red, 3);
        add(blue, 2);
        red.setStockQuantity(2);
        mvc.perform(get(CART).with(actor(buyer))).andExpect(jsonPath(FIRST + ".available").value(false))
                .andExpect(jsonPath(FIRST + ".unavailableReason").isNotEmpty())
                .andExpect(jsonPath("$.subtotal").value(20.5));
        product.setDeletedAt(java.time.LocalDateTime.now());
        mvc.perform(get(CART).with(actor(buyer))).andExpect(jsonPath("$.subtotal").value(0));
        mvc.perform(delete(ITEMS + "/" + firstId()).with(actor(buyer))).andExpect(jsonPath("$.totalQuantity").value(2));
        mvc.perform(delete(CART).with(actor(buyer))).andExpect(jsonPath("$.shops").isEmpty());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousFirstAddUsesOneCartAndOneLine() throws Exception {
        var start = new CountDownLatch(1);
        var ready = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var jobs = java.util.stream.IntStream.range(0,2).mapToObj(i -> pool.submit(() -> {
                ready.countDown();
                start.await(5,TimeUnit.SECONDS);
                return service.add(buyer, new AddCartItemRequest(red.getId(), BigDecimal.ONE));
            })).toList();
            assertThat(ready.await(5,TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var first = jobs.getFirst().get(10,TimeUnit.SECONDS);
            var second = jobs.getLast().get(10,TimeUnit.SECONDS);
            assertThat(first.cartId()).isEqualTo(second.cartId());
        }
        var rows = service.get(buyer).shops().getFirst().items();
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().quantity()).isEqualTo(2);
    }

    @Test
    void mergeRetriesUseMaximumAndReportRejectedSkus() throws Exception {
        add(red, 2);
        var body = "{\"items\":[" + item(red.getId(),"1") + "," + item(red.getId(),"4") + ","
                + item(blue.getId(),"6") + "," + item(Long.MAX_VALUE,"1") + "]}";
        for (int i = 0; i < 2; i++) {
            send(CART + "/merge", body).andExpect(status().isOk()).andExpect(jsonPath("$.totalQuantity").value(4))
                    .andExpect(jsonPath("$.rejected.length()").value(2));
        }
        send(CART + "/merge", "{\"items\":[" + item(red.getId(),"1") + "]}")
                .andExpect(jsonPath("$.totalQuantity").value(4));
        send(CART + "/merge", "{\"items\":[null]}").andExpect(status().isBadRequest());
    }

    @Test
    void wishlistIsIdempotentScopedAndRequiresVariantChoice() throws Exception {
        var url = WISH + "/" + product.getId();
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(url).with(actor(buyer))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andExpect(jsonPath("$.items[0].variantCount").value(2))
                    .andExpect(jsonPath("$.items[0].availableQuantity").value(10))
                    .andExpect(jsonPath("$.items[0].variantId").doesNotExist());
        }
        mvc.perform(get(WISH + "/ids").with(actor(other))).andExpect(jsonPath("$").isEmpty());
        mvc.perform(delete(url).with(actor(other))).andExpect(status().isOk());
        mvc.perform(get(WISH + "/ids").with(actor(buyer))).andExpect(jsonPath("$[0]").value(product.getId()));
        blue.setStatus("INACTIVE");
        mvc.perform(get(WISH).with(actor(buyer))).andExpect(jsonPath("$.items[0].variantId").value(red.getId()));
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(url).with(actor(buyer))).andExpect(jsonPath("$.items").isEmpty());
        }
        mvc.perform(put(WISH + "/" + Long.MAX_VALUE).with(actor(buyer))).andExpect(status().isNotFound());
    }

    @Test
    void mergeWishlistDeduplicatesAndReportsUnknownProducts() throws Exception {
        var ids = List.of(product.getId(),product.getId(),Long.MAX_VALUE);
        for (int i = 0; i < 2; i++) {
            send(WISH + "/merge", "{\"productIds\":" + ids + "}")
                    .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.rejected.length()").value(1));
        }
        send(WISH + "/merge", "{\"productIds\":[0]}").andExpect(status().isBadRequest());
    }

    @Test
    void requiresAuthenticatedCustomer() throws Exception {
        for (var path : List.of(CART, WISH, WISH + "/ids")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                    .user("store").roles("SELLER"))).andExpect(status().isForbidden());
        }
    }
}
