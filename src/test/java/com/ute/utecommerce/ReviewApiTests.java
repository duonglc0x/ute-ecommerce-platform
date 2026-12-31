package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.ReviewMediaRepository;
import com.ute.utecommerce.repository.ReviewRepository;
import com.ute.utecommerce.service.MediaService;
import com.ute.utecommerce.service.ReviewService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:reviews;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
class ReviewApiTests {
    private static final String MINE = "/api/customer/reviews";
    private static final String SELLER = "/api/seller/reviews";
    @Autowired MockMvc mvc;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @Autowired ReviewRepository reviews;
    @Autowired ReviewMediaRepository photos;
    @Autowired ReviewService service;
    @MockitoBean MediaService media;
    private User buyer, other;
    private Product product;
    private ProductVariant red;
    private Order order;
    private ShopOrder completed;
    private OrderItem first, second, shipping;
    private String publicPath, eligibility;

    private static String key() { return UUID.randomUUID().toString(); }

    private User user() {
        var u = new User();
        u.setFullName("Đỗ Minh Anh");
        u.setPasswordHash("unused");
        u.setEmail(key() + "@example.test");
        u.setPhone("0900000000");
        em.persist(u);
        return u;
    }

    private Product product() {
        var shop = new Shop();
        shop.setOwner(user());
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
        p.setName("Current name");
        p.setStatus(ProductStatus.ACTIVE);
        p.setApprovalStatus(ApprovalStatus.APPROVED);
        em.persist(p);
        return p;
    }

    private ProductVariant variant(Product product, String name) {
        var variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSku(key());
        variant.setName(name);
        variant.setPrice(BigDecimal.TEN);
        em.persist(variant);
        return variant;
    }

    private Order order() {
        var o = new Order();
        o.setUser(buyer);
        o.setOrderCode(key());
        o.setReceiverName("An");
        o.setReceiverPhone("0900000000");
        o.setProvince("HCM");
        o.setWard("A");
        o.setAddressDetail("B");
        o.setPaymentMethod("COD");
        o.setSubtotal(BigDecimal.TEN);
        o.setTotalAmount(BigDecimal.TEN);
        em.persist(o);
        return o;
    }

    private ShopOrder parcel(Order order, Shop shop, ShopOrderStatus status) {
        var parcel = new ShopOrder();
        parcel.setOrder(order);
        parcel.setShop(shop);
        parcel.setStatus(status);
        parcel.setShopOrderCode(key());
        parcel.setSubtotal(BigDecimal.TEN);
        parcel.setTotalAmount(BigDecimal.TEN);
        em.persist(parcel);
        return parcel;
    }

    private OrderItem item(ShopOrder parcel, ProductVariant variant) {
        var line = new OrderItem();
        line.setShopOrder(parcel);
        line.setVariant(variant);
        line.setProductName("Snapshot");
        line.setVariantName(variant.getName());
        line.setSku(variant.getSku());
        line.setUnitPrice(BigDecimal.TEN);
        line.setQuantity(1);
        line.setTotalPrice(BigDecimal.TEN);
        em.persist(line);
        return line;
    }

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(t -> {
            buyer = user();
            other = user();
            product = product();
            red = variant(product, "Red");
            order = order();
            completed = parcel(order, product.getShop(), ShopOrderStatus.COMPLETED);
            first = item(completed, red);
            second = item(completed, variant(product, "Blue"));
            var sellerB = product();
            shipping = item(parcel(order, sellerB.getShop(), ShopOrderStatus.SHIPPING), variant(sellerB, "Gray"));
        });
        publicPath = "/api/products/" + product.getId() + "/reviews";
        eligibility = "/api/customer/order-items/" + first.getId() + "/review-eligibility";
    }

    private static UsernamePasswordAuthenticationToken auth(User user, String role) {
        return UsernamePasswordAuthenticationToken.authenticated(user.getId(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private RequestPostProcessor customer(User user) {
        return authentication(auth(user, "CUSTOMER"));
    }

    private RequestPostProcessor seller(ShopOrder parcel) {
        return authentication(auth(parcel.getShop().getOwner(), "SELLER"));
    }

    private ResultActions submit(OrderItem item, String rating, String comment) throws Exception {
        return mvc.perform(multipart(MINE).param("orderItemId", item.getId().toString()).param("rating", rating)
                .param("comment", comment).with(customer(buyer)));
    }

    private Long reviewId() {
        return reviews.findByOrderItem_Id(first.getId()).orElseThrow().getId();
    }

    @Test
    void onlyCustomerOwnerCanSubmitAndReadTheirOwnReview() throws Exception {
        String id = first.getId().toString();
        mvc.perform(multipart(MINE).param("orderItemId", id).param("rating", "5"))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart(MINE).param("orderItemId", id).param("rating", "5").with(seller(completed)))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(MINE).param("orderItemId", id).param("rating", "5").with(customer(other))
                .param("userId", buyer.getId().toString())).andExpect(status().isNotFound());
        mvc.perform(multipart(MINE).param("orderItemId", "999999999").param("rating", "5").with(customer(buyer)))
                .andExpect(status().isNotFound());
        mvc.perform(get(eligibility).with(customer(other))).andExpect(status().isNotFound());
        mvc.perform(get(eligibility).with(customer(buyer))).andExpect(jsonPath("$.canReview").value(true));
        mvc.perform(multipart(MINE).param("orderItemId", id).param("rating", "5").with(customer(buyer))
                .param("userId", other.getId().toString()).param("productId", "9999").param("shopId", "9999"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.variantName").value("Red"));
        long reviewId = reviewId();
        mvc.perform(get(MINE + "/" + reviewId).with(customer(other))).andExpect(status().isNotFound());
        mvc.perform(get(MINE + "/" + reviewId).with(customer(buyer))).andExpect(status().isOk());
        mvc.perform(get(MINE).with(customer(buyer))).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(MINE).with(customer(other))).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(eligibility).with(customer(buyer))).andExpect(jsonPath("$.canReview").value(false))
                .andExpect(jsonPath("$.reviewed").value(true)).andExpect(jsonPath("$.reviewId").value(reviewId));
        submit(first, "3", "duplicate").andExpect(status().isConflict());
    }

    @Test
    void orderPagesRespectEachParcelAndAllowRepurchase() throws Exception {
        String orders = "/api/customer/orders";
        mvc.perform(get(orders).with(customer(buyer)))
                .andExpect(jsonPath("$.items[0].shops[0].items[0].canReview").value(true))
                .andExpect(jsonPath("$.items[0].shops[1].items[0].canReview").value(false));
        submit(shipping, "4", "").andExpect(status().isConflict());
        submit(first, "5", "Good").andExpect(status().isCreated());
        mvc.perform(get(orders + "/" + order.getId()).with(customer(buyer)))
                .andExpect(jsonPath("$.shops[0].items[0].orderItemId").value(first.getId()))
                .andExpect(jsonPath("$.shops[0].items[0].reviewId").value(reviewId()))
                .andExpect(jsonPath("$.shops[0].items[0].reviewed").value(true))
                .andExpect(jsonPath("$.shops[0].items[0].canReview").value(false))
                .andExpect(jsonPath("$.shops[0].items[1].canReview").value(true));
        var again = tx.execute(t -> item(parcel(order(), product.getShop(), ShopOrderStatus.COMPLETED), red));
        submit(again, "4", "Second order").andExpect(status().isCreated());
        mvc.perform(get(publicPath)).andExpect(jsonPath("$.items[0].comment").value("Second order"))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @ParameterizedTest
    @EnumSource(value=ShopOrderStatus.class, mode=EnumSource.Mode.EXCLUDE, names="COMPLETED")
    void blocksEveryOtherStatus(ShopOrderStatus status) throws Exception {
        tx.executeWithoutResult(t -> em.find(ShopOrder.class, completed.getId()).setStatus(status));
        submit(first, "5", "").andExpect(status().isConflict());
        mvc.perform(get(eligibility).with(customer(buyer))).andExpect(jsonPath("$.canReview").value(false));
        assertThat(reviews.existsByOrderItem_Id(first.getId())).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings={"0", "6", "3.5", "257", ""})
    void validatesIntegerRating(String rating) throws Exception {
        submit(first, rating, "").andExpect(status().isBadRequest());
    }

    @Test
    void validatesTextAndMediaLimitsAndRollsBackOnUploadError() throws Exception {
        submit(first, "3", "a".repeat(2001)).andExpect(status().isBadRequest());
        var invalid = new MockMultipartFile("images", "invalid.png", "image/png", new byte[]{1});
        var request = multipart(MINE);
        for (int i = 0; i < 6; i++) request.file(invalid);
        mvc.perform(request.param("orderItemId", first.getId().toString()).param("rating", "3")
                .with(customer(buyer))).andExpect(status().isBadRequest());
        verifyNoInteractions(media);
        when(media.reviews(anyList())).thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST));
        mvc.perform(multipart(MINE).file(invalid).param("orderItemId", first.getId().toString())
                .param("rating", "3").with(customer(buyer))).andExpect(status().isBadRequest());
        verify(media).reviews(anyList());
        assertThat(reviews.existsByOrderItem_Id(first.getId())).isFalse();
        submit(first, "3", "").andExpect(status().isCreated());
    }

    @Test
    void aggregatesAllSkusFiltersAndHidesModeratedReviewsWithoutLeakingProfile() throws Exception {
        mvc.perform(get(publicPath + "/summary")).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.average").value(0));
        var photo = new MockMultipartFile("images", "a.png", "image/png", Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="));
        when(media.reviews(anyList())).thenReturn(List.of(new MediaService.Asset("https://example.test/a", "a"),
                new MediaService.Asset("https://example.test/b", "b")));
        mvc.perform(multipart(MINE).file(photo).file(photo).param("orderItemId", first.getId().toString())
                .param("rating", "5").param("comment", "  Great  ").with(customer(buyer)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.images.length()").value(2));
        verify(media).reviews(argThat(batch -> batch.size() == 2));
        var id = reviewId();
        assertThat(photos.findByReview_IdOrderBySortOrderAscIdAsc(id))
                .extracting(ReviewMedia::getCloudinaryPublicId).containsExactly("a", "b");
        submit(second, "2", "   ").andExpect(status().isCreated());
        mvc.perform(get(publicPath + "/summary")).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.average").value(3.5))
                .andExpect(jsonPath("$.stars['5']").value(1)).andExpect(jsonPath("$.stars['2']").value(1));
        mvc.perform(get(publicPath).param("hasImages", "true")).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].images[1]").value("https://example.test/b"))
                .andExpect(jsonPath("$.items[0].reviewerName").value("Đ***"))
                .andExpect(jsonPath("$.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.items[0].phone").doesNotExist())
                .andExpect(jsonPath("$.items[0].userId").doesNotExist())
                .andExpect(jsonPath("$.items[0].comment").value("Great"));
        mvc.perform(get(publicPath).param("rating", "2")).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(publicPath).param("hasComment", "true")).andExpect(jsonPath("$.items.length()").value(1));
        assertThatThrownBy(() -> service.setVisibility(id, false, "Vi phạm")).isInstanceOf(ResponseStatusException.class);
        moderate(id, false);
        mvc.perform(get(publicPath + "/summary")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.average").value(2));
        mvc.perform(get(publicPath)).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].variantName").value("Blue"));
        submit(first, "2", "").andExpect(status().isConflict());
        moderate(id, true);
        mvc.perform(get(publicPath + "/summary")).andExpect(jsonPath("$.total").value(2));
    }

    private void moderate(Long reviewId, boolean visible) {
        try {
            SecurityContextHolder.getContext().setAuthentication(auth(other, "ADMIN"));
            service.setVisibility(reviewId, visible, visible ? null : "Vi phạm");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void onlyOwningShopCanReplyAndUpdateWithoutChangingCustomerData() throws Exception {
        submit(first, "1", "Not good").andExpect(status().isCreated());
        var path = SELLER + "/" + reviewId() + "/reply";
        var body = """
                {"reply":"First","rating":5,"comment":"Changed","status":"HIDDEN"}
                """;
        mvc.perform(get(SELLER).with(seller(shipping.getShopOrder()))).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(SELLER + "/summary").with(seller(completed))).andExpect(jsonPath("$.unanswered").value(1));
        mvc.perform(put(path).contentType("application/json").content(body).with(customer(buyer)))
                .andExpect(status().isForbidden());
        mvc.perform(put(path).contentType("application/json").content(body).with(seller(shipping.getShopOrder())))
                .andExpect(status().isNotFound());
        mvc.perform(put(path).contentType("application/json").content("{\"reply\":\" \"}").with(seller(completed)))
                .andExpect(status().isBadRequest());
        mvc.perform(put(path).contentType("application/json").content(body).with(seller(completed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(1))
                .andExpect(jsonPath("$.status").value("VISIBLE")).andExpect(jsonPath("$.comment").value("Not good"))
                .andExpect(jsonPath("$.sellerReply").value("First")).andExpect(jsonPath("$.repliedAt").isNotEmpty());
        mvc.perform(put(path).contentType("application/json").content("{\"reply\":\"Updated\"}").with(seller(completed)))
                .andExpect(status().isOk());
        mvc.perform(get(SELLER).with(seller(completed)).param("q", "snap").param("rating", "1").param("replied", "true"))
                .andExpect(jsonPath("$.items[0].sellerReply").value("Updated"));
        mvc.perform(get(SELLER).with(seller(completed)).param("replied", "false")).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(SELLER + "/summary").with(seller(completed))).andExpect(jsonPath("$.unanswered").value(0));
        mvc.perform(get(publicPath)).andExpect(jsonPath("$.items[0].sellerReply").value("Updated"));
    }

    @Test
    void paginationReturnsDisjointNewestFirstResults() throws Exception {
        tx.executeWithoutResult(t -> {
            for (int i = 0; i < 11; i++) {
                var repeat = item(parcel(order(), product.getShop(), ShopOrderStatus.COMPLETED), red);
                var review = new Review();
                review.setUser(buyer);
                review.setOrderItem(repeat);
                review.setRating((byte) 4);
                review.setComment("Review " + i);
                em.persist(review);
            }
        });
        mvc.perform(get(publicPath)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(10))
                .andExpect(jsonPath("$.items[0].comment").value("Review 10"));
        mvc.perform(get(publicPath).param("page", "1")).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].comment").value("Review 0"));
        mvc.perform(get(publicPath).param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void concurrentRequestsCreateExactlyOneReview() throws Exception {
        var barrier = new CyclicBarrier(2);
        Callable<Integer> request = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return submit(first, "4", "Once").andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(request);
            var b = pool.submit(request);
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        mvc.perform(get(publicPath + "/summary")).andExpect(jsonPath("$.total").value(1));
    }
}
