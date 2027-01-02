package com.ute.utecommerce;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.dto.Products.*;
import com.ute.utecommerce.entity.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:products;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
class ProductApiTests {
    private static final String SELLER = "/api/seller/products";
    private static final String ADMIN = "/api/admin/products";
    private static final String CATALOG = "/api/catalog/products";
    private static final String PHOTO = "https://example.org/speaker.jpg";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TransactionTemplate transactions;
    @Autowired EntityManager em;
    private String key;
    private Long parent, category, brand, blue, black;
    private RequestPostProcessor seller, otherSeller, admin, ownerAsAdmin;

    // Each HTTP call uses its own transaction so rounding of updatedAt and rollback are exercised.
    @BeforeEach
    void prepare(TestInfo info) {
        key = info.getTestMethod().orElseThrow().getName().toLowerCase(Locale.ROOT);
        transactions.executeWithoutResult(tx -> {
            seller = principal("owner", "SELLER");
            otherSeller = principal("other", "SELLER");
            admin = principal("reviewer", "ADMIN");
            Category root = category("audio", null);
            parent = root.getId();
            category = category("speakers", root).getId();
            Brand maker = new Brand();
            maker.setName("HiFi");
            maker.setSlug("hifi-" + key);
            em.persist(maker);
            brand = maker.getId();
            Attribute color = new Attribute();
            color.setName("Màu");
            color.setCode("color-" + key);
            em.persist(color);
            blue = value(color, "Blue");
            black = value(color, "Black");
        });
    }

    private RequestPostProcessor principal(String prefix, String role) {
        String slug = prefix + "-" + key;
        User user = new User();
        user.setFullName(prefix);
        user.setEmail(slug + "@example.org");
        user.setPasswordHash("unused");
        em.persist(user);
        if (role.equals("SELLER")) {
            Shop shop = new Shop();
            shop.setOwner(user);
            shop.setName(prefix);
            shop.setSlug(slug);
            shop.setStatus(ShopStatus.ACTIVE);
            em.persist(shop);
        }
        if (prefix.equals("owner")) ownerAsAdmin = authenticated(user.getId(), "ADMIN");
        return authenticated(user.getId(), role);
    }

    private RequestPostProcessor authenticated(Long id, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private Category category(String name, Category ancestor) {
        Category row = new Category();
        row.setName(name);
        row.setSlug(name + "-" + key);
        row.setParent(ancestor);
        em.persist(row);
        return row;
    }

    private Long value(Attribute attribute, String name) {
        AttributeValue row = new AttributeValue();
        row.setAttribute(attribute);
        row.setValue(name);
        em.persist(row);
        return row.getId();
    }

    private Sku sku(Long id, String color, Long colorId, int price, Integer stock) {
        return new Sku(id, color + "-" + key, color, BigDecimal.valueOf(price), BigDecimal.valueOf(200000),
                stock == null ? null : BigDecimal.valueOf(stock), 350, null, "ACTIVE", List.of(colorId));
    }

    private Edit edit(LocalDateTime updatedAt, Sku... skus) {
        return new Edit((updatedAt == null ? "Speaker " : "Speaker Pro ") + key, key, category, brand,
                "Loa", "Loa không dây", ProductStatus.ACTIVE, updatedAt,
                List.of(new Photo(PHOTO), new Photo("https://example.org/back.jpg")),
                List.of(new Spec("Công suất", "10 W")), List.of(skus));
    }

    private Detail detail(ResultActions call) throws Exception {
        var response = call.andExpect(status().isOk()).andReturn().getResponse();
        return json.readValue(response.getContentAsByteArray(), Detail.class);
    }

    private Detail create() throws Exception {
        Edit body = edit(null, sku(null, "BLUE", blue, 100000, 5), sku(null, "BLACK", black, 150000, 7));
        return detail(mvc.perform(post(SELLER).with(seller)
                .contentType("application/json").content(json.writeValueAsBytes(body))));
    }

    private ResultActions update(Long id, RequestPostProcessor actor, Edit body) throws Exception {
        return mvc.perform(put(SELLER + "/" + id).with(actor)
                .contentType("application/json").content(json.writeValueAsBytes(body)));
    }

    private ResultActions approve(Long id, LocalDateTime timestamp, RequestPostProcessor reviewer) throws Exception {
        Decision decision = new Decision(ApprovalStatus.APPROVED, null, timestamp);
        return mvc.perform(put(ADMIN + "/" + id + "/approval").with(reviewer)
                .contentType("application/json").content(json.writeValueAsBytes(decision)));
    }

    private void assertHidden(Long id) throws Exception {
        mvc.perform(get(CATALOG).param("q", key)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(CATALOG + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void storeCatalogIsScopedBySlugAndUsesThePublicVisibilityRules() throws Exception {
        var product = create();
        String store = "/api/shops/owner-" + key;
        mvc.perform(get(store)).andExpect(status().isOk()).andExpect(jsonPath("$.productCount").value(0))
                .andExpect(jsonPath("$.ownerId").doesNotExist()).andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.accountNumber").doesNotExist());
        approve(product.id(), product.updatedAt(), admin).andExpect(status().isOk());
        mvc.perform(get(store)).andExpect(jsonPath("$.productCount").value(1));
        mvc.perform(get(store + "/products").param("categoryId", parent.toString())
                        .param("sort","priceAsc").param("q",key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(product.id()))
                .andExpect(jsonPath("$.items[0].shopSlug").value("owner-" + key));
        mvc.perform(get("/api/shops/other-" + key + "/products")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(CATALOG + "/" + product.id())).andExpect(jsonPath("$.shopSlug").value("owner-" + key));
        transactions.executeWithoutResult(tx -> em.find(Shop.class, product.shopId()).getOwner()
                .setStatus(com.ute.utecommerce.constant.UserStatus.BANNED));
        mvc.perform(get(store)).andExpect(status().isNotFound());
        mvc.perform(get(store + "/products")).andExpect(status().isNotFound());
        transactions.executeWithoutResult(tx -> {
            var shop = em.find(Shop.class, product.shopId());
            shop.getOwner().setStatus(com.ute.utecommerce.constant.UserStatus.ACTIVE);
            shop.setStatus(ShopStatus.SUSPENDED);
        });
        mvc.perform(get(store)).andExpect(status().isNotFound());
        mvc.perform(get(store + "/products")).andExpect(status().isNotFound());
        assertHidden(product.id());
    }

    @Test
    void promotionsReturnOnlyMatchingSkusFromVisibleShops() throws Exception {
        var body = edit(null, sku(null, "BLUE", blue, 200000, 5), sku(null, "BLACK", black, 150000, 7));
        var created = detail(mvc.perform(post(SELLER).with(seller)
                .contentType("application/json").content(json.writeValueAsBytes(body))));
        detail(approve(created.id(), created.updatedAt(), admin));
        mvc.perform(get(CATALOG).param("brandId", brand.toString()).param("q", "OWNER").param("discounted", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].variantCount").value(1))
                .andExpect(jsonPath("$.items[0].price").value(150000))
                .andExpect(jsonPath("$.items[0].availableQuantity").value(7))
                .andExpect(jsonPath("$.items[0].variantId").isNumber());
        mvc.perform(get(CATALOG).param("q", "BLUE-" + key).param("discounted", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void approvalAndCatalogVisibility() throws Exception {
        Detail created = create();
        assertThat(created.status()).isEqualTo(ProductStatus.ACTIVE);
        assertThat(created.approvalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertHidden(created.id());
        mvc.perform(get(ADMIN).with(admin).param("approvalStatus", "PENDING").param("q", key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        approve(created.id(), created.updatedAt(), ownerAsAdmin).andExpect(status().isForbidden());
        approve(created.id(), created.updatedAt().minusDays(1), admin).andExpect(status().isConflict());
        Detail reviewed = detail(approve(created.id(), created.updatedAt(), admin));
        assertThat(reviewed.approvalStatus()).isEqualTo(ApprovalStatus.APPROVED);
        mvc.perform(get(CATALOG).param("q", key).param("categoryId", parent.toString())
                        .param("brandId", brand.toString()).param("inStock", "true").param("sort", "priceAsc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].price").value(100000))
                .andExpect(jsonPath("$.items[0].availableQuantity").value(12))
                .andExpect(jsonPath("$.items[0].imageUrl").value(PHOTO));
        mvc.perform(get(CATALOG).param("q", key).param("minPrice", "120000"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].price").value(150000))
                .andExpect(jsonPath("$.items[0].availableQuantity").value(7));
        mvc.perform(get(CATALOG).param("q", "black-" + key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].price").value(150000))
                .andExpect(jsonPath("$.items[0].variantId").value(created.variants().getLast().id()))
                .andExpect(jsonPath("$.items[0].availableQuantity").value(7));
        Detail visible = detail(mvc.perform(get(CATALOG + "/" + created.id())));
        assertThat(visible.images()).containsExactly(new Photo(PHOTO), new Photo("https://example.org/back.jpg"));
        assertThat(visible.specifications()).containsExactly(new Spec("Công suất", "10 W"));
        assertThat(visible.variants()).extracting(Variant::attributeValueIds).containsExactly(List.of(blue), List.of(black));
        transactions.executeWithoutResult(tx -> em.find(Category.class, parent).setStatus("INACTIVE"));
        assertHidden(created.id());
        transactions.executeWithoutResult(tx -> {
            em.find(Category.class, parent).setStatus("ACTIVE");
            em.find(Brand.class, brand).setStatus("INACTIVE");
        });
        assertHidden(created.id());
    }

    @Test
    void publicPagesAndProtectedManagement() throws Exception {
        mvc.perform(get("/manage")).andExpect(status().isOk()).andExpect(view().name("admin/manage"));
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("home"));
        for (var url : List.of("/products", "/products/12")) {
            mvc.perform(get(url)).andExpect(status().isOk()).andExpect(view().name("catalog"));
        }
        mvc.perform(get("/api/catalog/options")).andExpect(status().isOk());
        mvc.perform(get(CATALOG).param("minPrice","2").param("maxPrice","1")).andExpect(status().isBadRequest());
        mvc.perform(get(CATALOG).param("sort","unknown")).andExpect(status().isBadRequest());
        mvc.perform(get(SELLER)).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN).with(seller)).andExpect(status().isForbidden());
        mvc.perform(get(SELLER).with(admin)).andExpect(status().isForbidden());
    }

    @Test
    void rejectionRequiresReasonAndResubmission() throws Exception {
        Detail saved = create();
        String path = ADMIN + "/" + saved.id() + "/approval";
        for (String reason : List.of("  ", "Thiếu thông tin")) {
            var request = new Decision(ApprovalStatus.REJECTED, reason, saved.updatedAt());
            mvc.perform(put(path).with(admin).contentType("application/json").content(json.writeValueAsBytes(request)))
                    .andExpect(reason.isBlank() ? status().isBadRequest() : status().isOk());
        }
        assertHidden(saved.id());
        Detail rejected = detail(mvc.perform(get(SELLER + "/" + saved.id()).with(seller)));
        assertThat(rejected.rejectionReason()).isEqualTo("Thiếu thông tin");
        approve(saved.id(), rejected.updatedAt(), admin).andExpect(status().isConflict());
        Edit changes = edit(rejected.updatedAt(), sku(saved.variants().getFirst().id(), "BLUE", blue, 90000, null),
                sku(saved.variants().getLast().id(), "BLACK", black, 150000, null));
        Detail resubmitted = detail(update(saved.id(), seller, changes));
        assertThat(resubmitted.rejectionReason()).isNull();
        approve(saved.id(), resubmitted.updatedAt(), admin).andExpect(status().isOk());
        mvc.perform(get(CATALOG + "/" + saved.id())).andExpect(status().isOk());
    }

    @Test
    void ownershipEditingStockAndDeletion() throws Exception {
        Detail created = create();
        Detail approved = detail(approve(created.id(), created.updatedAt(), admin));
        Long id = approved.id();
        Long first = approved.variants().getFirst().id();
        Long second = approved.variants().getLast().id();
        Edit changes = edit(approved.updatedAt(), sku(first, "BLUE", blue, 90000, null),
                sku(second, "BLACK", black, 150000, null));
        mvc.perform(get(SELLER + "/" + id).with(otherSeller)).andExpect(status().isNotFound());
        mvc.perform(get(SELLER).with(otherSeller)).andExpect(jsonPath("$.totalElements").value(0));
        update(id, otherSeller, changes).andExpect(status().isNotFound());
        mvc.perform(delete(SELLER + "/" + id).with(otherSeller)).andExpect(status().isNotFound());
        Detail edited = detail(update(id, seller, changes));
        assertThat(edited.approvalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertHidden(id);
        update(id, seller, changes).andExpect(status().isConflict());
        Detail saved = detail(mvc.perform(get(SELLER + "/" + id).with(seller)));
        assertThat(saved.variants()).extracting(Variant::id).containsExactly(first, second);
        assertThat(saved.variants()).extracting(Variant::availableQuantity).containsExactly(5, 7);
        assertThat(saved.variants().getFirst().price()).isEqualByComparingTo("90000");
        for (Variant variant : saved.variants()) {
            mvc.perform(get("/api/seller/inventory/" + variant.id() + "/history").with(seller))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.items[0].transactionType").value("INITIAL"))
                    .andExpect(jsonPath("$.items[0].stockAfter").value(variant.availableQuantity()));
        }
        mvc.perform(delete(SELLER + "/" + id).with(seller)).andExpect(status().isNoContent());
        mvc.perform(get(SELLER + "/" + id).with(seller)).andExpect(status().isNotFound());
        mvc.perform(get(SELLER).with(seller)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void invalidEditsAreAtomic() throws Exception {
        Detail saved = create();
        Long first = saved.variants().getFirst().id();
        Long second = saved.variants().getLast().id();
        LocalDateTime time = saved.updatedAt();
        Sku one = sku(first, "BLUE", blue, 90000, null);
        Sku two = sku(second, "BLACK", black, 150000, null);
        update(saved.id(), seller, edit(time, one, sku(second, "BLACK", blue, 150000, null)))
                .andExpect(status().isBadRequest());
        update(saved.id(), seller, edit(time, sku(first, "BLUE", blue, 90000, 99), two))
                .andExpect(status().isBadRequest());
        update(saved.id(), seller, edit(time, one)).andExpect(status().isBadRequest());
        update(saved.id(), seller, edit(time, sku(first, "BLUE", blue, -1, null), two))
                .andExpect(status().isBadRequest());
        Detail unchanged = detail(mvc.perform(get(SELLER + "/" + saved.id()).with(seller)));
        assertThat(unchanged.name()).isEqualTo(saved.name());
        assertThat(unchanged.updatedAt()).isEqualTo(time);
        assertThat(unchanged.variants()).extracting(Variant::availableQuantity).containsExactly(5, 7);
        assertThat(unchanged.variants().getFirst().price()).isEqualByComparingTo("100000");
    }
}
