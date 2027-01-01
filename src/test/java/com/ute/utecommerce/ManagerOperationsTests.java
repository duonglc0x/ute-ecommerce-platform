package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.ManagerOperations.Moderation;
import com.ute.utecommerce.dto.Products.Detail;
import com.ute.utecommerce.entity.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:managerOps;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
@Transactional
class ManagerOperationsTests {
    private static final String API = "/api/manager/";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EntityManager em;
    private User manager, seller;
    private Shop shop;
    private Product product;
    private Category category;
    private ProductVariant sku;
    private RequestPostProcessor asManager;

    private static RequestPostProcessor as(User user, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private User user(String name) {
        var user = new User();
        user.setEmail(name + "@example.test");
        user.setFullName(name);
        user.setPasswordHash("unused");
        em.persist(user);
        return user;
    }

    private Shop shop(User owner, String slug, ShopStatus status) {
        var store = new Shop();
        store.setOwner(owner);
        store.setSlug(slug);
        store.setName(slug);
        store.setStatus(status);
        em.persist(store);
        return store;
    }

    @BeforeEach
    void prepare() {
        manager = user("manager");
        asManager = as(manager, "MANAGER");
        seller = user("bookseller");
        shop = shop(seller, "store", ShopStatus.ACTIVE);
        category = new Category();
        category.setSlug("books");
        category.setName("Sách");
        em.persist(category);
        product = new Product();
        product.setShop(shop);
        product.setCategory(category);
        product.setName("Sách tham khảo");
        product.setSlug("sach");
        product.setStatus(ProductStatus.ACTIVE);
        em.persist(product);
        sku = new ProductVariant();
        sku.setProduct(product);
        sku.setSku("BOOK-2026");
        sku.setPrice(BigDecimal.TEN);
        sku.setStockQuantity(7);
        em.persist(sku);
        em.flush();
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(API + path).with(asManager)).andExpect(status().isOk());
    }

    @Test
    void dashboardAndQueuesUseFullCountsAndConsistentFilters() throws Exception {
        for (int i = 0; i < 14; i++) shop(user("member" + i), "shop-" + i, ShopStatus.PENDING);
        var date = shop.getCreatedAt().toLocalDate();
        read("dashboard").andExpect(jsonPath("$.totalShops").value(15))
                .andExpect(jsonPath("$.pendingShops").value(14))
                .andExpect(jsonPath("$.activeShops").value(1))
                .andExpect(jsonPath("$.recentShops.length()").value(5))
                .andExpect(jsonPath("$.pendingProducts").value(1))
                .andExpect(jsonPath("$.pendingItems[0].id").value(product.getId()));
        read("shops?status=PENDING&page=1&sort=oldest&from=" + date + "&to=" + date)
                .andExpect(jsonPath("$.totalElements").value(14))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));
        read("shops?q=bookseller&sort=name").andExpect(jsonPath("$.items[0].productCount").value(1));
        read("shops/" + shop.getId()).andExpect(jsonPath("$.name").value("store"))
                .andExpect(jsonPath("$.products[0].name").value(product.getName()))
                .andExpect(jsonPath("$.history").isArray())
                .andExpect(jsonPath("$.bankAccount").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        read("products?q=book-2026&status=PENDING&shopId=" + shop.getId() + "&categoryId=" + category.getId())
                .andExpect(jsonPath("$.items[0].name").value(product.getName()));
        read("products/" + product.getId()).andExpect(jsonPath("$.variants[0].availableQuantity").value(7));
        mvc.perform(get(API + "shops?from=2026-01-05&to=2026-01-04").with(asManager))
                .andExpect(status().isBadRequest());
        mvc.perform(get(API + "shops?sort=unknown").with(asManager)).andExpect(status().isBadRequest());
        mvc.perform(get(API + "products?page=-1").with(asManager)).andExpect(status().isBadRequest());
        mvc.perform(get(API + "products?status=ANY").with(asManager)).andExpect(status().isBadRequest());
        mvc.perform(get(API + "dashboard").with(as(seller, "SELLER"))).andExpect(status().isForbidden());
        mvc.perform(get(API + "dashboard").with(as(manager, "ADMIN"))).andExpect(status().isOk());
    }

    private ResultActions moderate(String action, String reason) throws Exception {
        return mvc.perform(post(API + "products/" + product.getId() + "/" + action).with(asManager)
                .contentType("application/json").content(json.writeValueAsBytes(new Moderation(product.getUpdatedAt(), reason))));
    }

    private void assertAudit(String... actions) {
        em.flush();
        var logs = em.createQuery("select a from AuditLog a order by a.id", AuditLog.class).getResultList();
        assertThat(logs).extracting(AuditLog::getAction).containsExactly(actions);
        assertThat(logs).allMatch(log -> log.getUser().getId().equals(manager.getId()));
    }

    @Test
    void approveHideRestoreUseSameProductWithoutChangingSkuOrAllowingDoubleApproval() throws Exception {
        String catalog = "/api/catalog/products/" + product.getId();
        var response = moderate("approve", null).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readValue(response.getContentAsByteArray(), Detail.class).approvalStatus())
                .isEqualTo(ApprovalStatus.APPROVED);
        mvc.perform(get(catalog)).andExpect(status().isOk());
        moderate("approve", null).andExpect(status().isConflict());
        moderate("hide", " ").andExpect(status().isBadRequest());
        moderate("hide", "Vi phạm").andExpect(status().isOk());
        read("products?status=HIDDEN").andExpect(jsonPath("$.items[0].rejectionReason").value("Vi phạm"));
        mvc.perform(get(catalog)).andExpect(status().isNotFound());
        moderate("restore", null).andExpect(status().isOk());
        mvc.perform(get(catalog)).andExpect(status().isOk());
        assertThat(sku.getStockQuantity()).isEqualTo(7);
        assertThat(sku.getPrice()).isEqualByComparingTo(BigDecimal.TEN);
        assertAudit("PRODUCT_APPROVED", "PRODUCT_HIDDEN", "PRODUCT_RESTORED");
        assertThat(em.createQuery("select count(n) from Notification n where n.user.id = :user and n.type = 'PRODUCT_APPROVED'", Long.class)
                .setParameter("user", seller.getId()).getSingleResult()).isOne();
        read("dashboard").andExpect(jsonPath("$.recentActivity[0].action").value("PRODUCT_RESTORED"));
    }

    @Test
    void rejectRequiresReasonAndDecisionCannotApproveSuspendedStoreOrRestoreSellerPausedProduct() throws Exception {
        shop.setStatus(ShopStatus.SUSPENDED);
        moderate("approve", null).andExpect(status().isConflict());
        shop.setStatus(ShopStatus.ACTIVE);
        moderate("reject", "<script>").andExpect(status().isBadRequest());
        moderate("reject", null).andExpect(status().isBadRequest());
        moderate("reject", "Sai danh mục").andExpect(status().isOk());
        mvc.perform(get("/api/seller/products/" + product.getId()).with(as(seller, "SELLER")))
                .andExpect(jsonPath("$.rejectionReason").value("Sai danh mục"));
        assertAudit("PRODUCT_REJECTED");
        product.setStatus(ProductStatus.INACTIVE);
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        product.setRejectionReason(null);
        em.flush();
        moderate("restore", null).andExpect(status().isConflict());
        read("products?status=INACTIVE").andExpect(jsonPath("$.totalElements").value(1));
    }

    private ShopOrder parcel(User buyer, ShopOrderStatus status) {
        var order = new Order();
        order.setUser(buyer);
        order.setOrderCode("order-" + status);
        order.setReceiverName("An");
        order.setReceiverPhone("0900000000");
        order.setProvince("HCM");
        order.setWard("A");
        order.setAddressDetail("B");
        order.setPaymentMethod("COD");
        order.setSubtotal(BigDecimal.TEN);
        order.setTotalAmount(BigDecimal.TEN);
        em.persist(order);
        var part = new ShopOrder();
        part.setOrder(order);
        part.setShop(shop);
        part.setStatus(status);
        part.setShopOrderCode("parcel-" + status);
        part.setSubtotal(BigDecimal.TEN);
        part.setTotalAmount(BigDecimal.TEN);
        em.persist(part);
        return part;
    }

    @Test
    void readOnlyOrdersFilterByParcelStatusWithoutExposingShippingAddress() throws Exception {
        var buyer = user("buyer");
        parcel(buyer, ShopOrderStatus.PROCESSING);
        parcel(buyer, ShopOrderStatus.COMPLETED);
        read("dashboard").andExpect(jsonPath("$.processingOrders").value(1));
        read("orders?status=PROCESSING&q=parcel").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].orderCode").value("order-PROCESSING"))
                .andExpect(jsonPath("$.items[0].receiverPhone").doesNotExist());
    }

    @Test
    void reviewVisibilityUsesReasonAndAuditWhileKeepingAuthorsContentAndRecalculatingAverage() throws Exception {
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        var buyer = user("buyer");
        var line = new OrderItem();
        line.setShopOrder(parcel(buyer, ShopOrderStatus.COMPLETED));
        line.setVariant(sku);
        line.setProductName("Sách");
        line.setSku(sku.getSku());
        line.setUnitPrice(BigDecimal.TEN);
        line.setTotalPrice(BigDecimal.TEN);
        line.setQuantity(1);
        em.persist(line);
        var review = new Review();
        review.setOrderItem(line);
        review.setUser(buyer);
        review.setRating((byte) 2);
        review.setComment("Chờ lâu");
        review.setSellerReply("Đã nhận phản hồi");
        em.persist(review);
        var image = new ReviewMedia();
        image.setReview(review);
        image.setMediaType(MediaType.IMAGE);
        image.setMediaUrl("https://example.test/review.jpg");
        image.setCloudinaryPublicId("sample");
        em.persist(image);
        em.flush();

        String item = "reviews/" + review.getId();
        String action = API + item + "/visibility";
        String hide = """
                {"visible":false,"reason":"Spam","rating":1,"comment":"edited"}
                """;
        String summary = "/api/products/" + product.getId() + "/reviews/summary";
        read("reviews?rating=2&status=VISIBLE&q=buyer&shopId=" + shop.getId())
                .andExpect(jsonPath("$.items[0].images[0]").value(image.getMediaUrl()));
        read(item).andExpect(jsonPath("$.sellerReply").value("Đã nhận phản hồi"));
        for (String role : List.of("SELLER", "MANAGER")) {
            mvc.perform(patch(action).with(as(seller, role)).contentType("application/json").content(hide))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(patch(action).with(asManager).contentType("application/json").content("{\"visible\":false}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(action).with(asManager).contentType("application/json").content(hide))
                .andExpect(status().isNoContent());
        mvc.perform(get(summary)).andExpect(jsonPath("$.average").value(0));
        read("reviews?status=HIDDEN").andExpect(jsonPath("$.items[0].comment").value("Chờ lâu"))
                .andExpect(jsonPath("$.items[0].rating").value(2));
        mvc.perform(patch(action).with(asManager).contentType("application/json").content("{\"visible\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(summary)).andExpect(jsonPath("$.average").value(2));
        assertAudit("REVIEW_HIDDEN", "REVIEW_RESTORED");
    }
}
