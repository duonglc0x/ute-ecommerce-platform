package com.ute.utecommerce;

import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.service.InventoryService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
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

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:inventory;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
@Transactional
class InventoryApiTests {
    private static final String API = "/api/seller/inventory";
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired InventoryService inventory;
    @Autowired TransactionTemplate transactions;

    private record Stock(Long actor, ProductVariant variant) {
        String path() { return API + "/" + variant.getId(); }
        RequestPostProcessor seller() { return role(actor, "SELLER"); }
    }

    private static RequestPostProcessor role(Long actor, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(actor, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private Stock stock(String slug, int opening) {
        var owner = new User();
        owner.setEmail(slug + "@example.org");
        owner.setFullName(slug);
        owner.setPasswordHash("unused");
        em.persist(owner);
        var shop = new Shop();
        shop.setName(slug);
        shop.setSlug(slug);
        shop.setOwner(owner);
        shop.setStatus(ShopStatus.ACTIVE);
        em.persist(shop);
        var category = new Category();
        category.setName(slug);
        category.setSlug(slug);
        em.persist(category);
        var product = new Product();
        product.setName("Speaker");
        product.setSlug(slug);
        product.setShop(shop);
        product.setCategory(category);
        em.persist(product);
        var variant = new ProductVariant();
        variant.setProduct(product);
        variant.setName("Silver");
        variant.setSku("SP-" + slug);
        variant.setPrice(BigDecimal.TEN);
        em.persist(variant);
        inventory.openingStock(variant, opening, owner.getId());
        return new Stock(owner.getId(), variant);
    }

    private ResultActions adjust(Stock item, String delta, long version) throws Exception {
        return mvc.perform(post(item.path() + "/adjust").with(item.seller()).contentType("application/json")
                .content("""
                        {"delta":%s,"version":%d,"note":"  Kiểm kê  "}
                        """.formatted(delta, version)));
    }

    @Test
    void tracksOpeningAndManualChangeAndProtectsReservations() throws Exception {
        Stock item = stock("blue", 10);
        item.variant.setReservedQuantity(3);
        em.flush();
        long version = item.variant.getVersion();
        for (String term : List.of("sp-blue", "speaker", "SILVER")) {
            mvc.perform(get(API).with(item.seller()).param("q", term))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.items[0].availableQuantity").value(7));
        }
        adjust(item, "-8", version).andExpect(status().isConflict());
        adjust(item, "-7", version).andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(3))
                .andExpect(jsonPath("$.availableQuantity").value(0))
                .andExpect(jsonPath("$.version").value(version + 1));
        adjust(item, "5", version).andExpect(status().isConflict());
        mvc.perform(get(item.path() + "/history").with(item.seller()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].transactionType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.items[0].stockBefore").value(10))
                .andExpect(jsonPath("$.items[0].quantityDelta").value(-7))
                .andExpect(jsonPath("$.items[0].stockAfter").value(3))
                .andExpect(jsonPath("$.items[0].note").value("Kiểm kê"))
                .andExpect(jsonPath("$.items[1].transactionType").value("INITIAL"))
                .andExpect(jsonPath("$.items[1].stockBefore").value(0))
                .andExpect(jsonPath("$.items[1].stockAfter").value(10));
        assertThat(em.createQuery("select t.createdBy.id from InventoryTransaction t where t.variant = :v", Long.class)
                .setParameter("v", item.variant).getResultList()).containsExactly(item.actor, item.actor);
    }

    @Test
    void rejectsInvalidRequestsWithoutLoggingChanges() throws Exception {
        Stock item = stock("green", 0);
        mvc.perform(get(API).with(item.seller()).param("page", "-1")).andExpect(status().isBadRequest());
        adjust(item, "-1", 0).andExpect(status().isConflict());
        for (String delta : List.of("0", "1.5", "2147483648", "null")) {
            adjust(item, delta, 0).andExpect(status().isBadRequest());
        }
        mvc.perform(get(item.path() + "/history").with(item.seller())).andExpect(jsonPath("$.totalElements").value(0));
        adjust(item, "2147483647", 0).andExpect(status().isOk());
        adjust(item, "1", 1).andExpect(status().isBadRequest());
        assertThat(item.variant.getStockQuantity()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void enforcesSellerRoleOwnershipShopStatusAndSoftDeletion() throws Exception {
        Stock first = stock("first", 1);
        Stock second = stock("second", 2);
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
        mvc.perform(get(API).with(role(first.actor, "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(API).with(first.seller())).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].sku").value("SP-first"));
        mvc.perform(get(first.path() + "/history").with(second.seller())).andExpect(status().isNotFound());
        adjust(new Stock(second.actor, first.variant), "1", 1).andExpect(status().isNotFound());
        first.variant.getProduct().setDeletedAt(LocalDateTime.now());
        second.variant.getProduct().getShop().setStatus(ShopStatus.SUSPENDED);
        em.flush();
        mvc.perform(get(API).with(first.seller())).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(first.path() + "/history").with(first.seller())).andExpect(status().isNotFound());
        adjust(first, "1", 1).andExpect(status().isNotFound());
        mvc.perform(get(API).with(second.seller())).andExpect(status().isForbidden());
        adjust(second, "1", 1).andExpect(status().isForbidden());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousAdjustmentsOfSameVersionOnlyApplyOnce() throws Exception {
        Stock item = transactions.execute(tx -> stock("concurrent", 5));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var attempts = executor.submit(() -> {
                start.await();
                return adjust(item, "-2", 1).andReturn().getResponse().getStatus();
            });
            start.countDown();
            int response = adjust(item, "-2", 1).andReturn().getResponse().getStatus();
            assertThat(List.of(response, attempts.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        mvc.perform(get(API).with(item.seller())).andExpect(jsonPath("$.items[0].stockQuantity").value(3));
        mvc.perform(get(item.path() + "/history").with(item.seller())).andExpect(jsonPath("$.totalElements").value(2));
    }
}
