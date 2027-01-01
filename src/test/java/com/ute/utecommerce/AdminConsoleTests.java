package com.ute.utecommerce;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.entity.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:adminconsole;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
@Transactional
class AdminConsoleTests {
    private static final String API = "/api/admin/console/";
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;

    private RequestPostProcessor role(long id, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void protectedAndValidated() throws Exception {
        mvc.perform(get(API + "users")).andExpect(status().isUnauthorized());
        mvc.perform(get(API + "users").with(role(1,"SELLER"))).andExpect(status().isForbidden());
        mvc.perform(get(API + "orders?page=-1").with(role(1,"ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get(API + "orders/199").with(role(1,"ADMIN"))).andExpect(status().isNotFound());
    }

    @Test
    void realDataProjectionsAndMembershipPrivacy() throws Exception {
        var u = new User();
        u.setFullName("An"); u.setEmail("an@example.test"); u.setPasswordHash("unused");
        em.persist(u);
        var user = role(u.getId(), "ADMIN");
        var shop = new Shop();
        shop.setName("Shop"); shop.setSlug("shop"); shop.setOwner(u); em.persist(shop);
        var order = new Order();
        order.setOrderCode("A22"); order.setUser(u); order.setReceiverName("An"); order.setReceiverPhone("0000000000");
        order.setAddressDetail("Street"); order.setWard("Ward"); order.setProvince("Province");
        order.setSubtotal(BigDecimal.TEN); order.setTotalAmount(BigDecimal.TEN); order.setPaymentMethod("COD");
        em.persist(order);
        var sub = new ShopOrder();
        sub.setShop(shop); sub.setOrder(order); sub.setShopOrderCode("A22-B"); sub.setSubtotal(BigDecimal.TEN);
        sub.setTotalAmount(BigDecimal.TEN); sub.setStatus(ShopOrderStatus.COMPLETED); em.persist(sub);
        var category = new Category(); category.setName("Audio"); category.setSlug("audio"); em.persist(category);
        var item = new Product(); item.setShop(shop); item.setName("Pods"); item.setSlug("pods"); item.setCategory(category); em.persist(item);
        var sku = new ProductVariant(); sku.setProduct(item); sku.setSku("A1"); sku.setPrice(BigDecimal.TEN); em.persist(sku);
        var line = new OrderItem(); line.setShopOrder(sub); line.setProductName("Pods"); line.setSku("A1"); line.setVariant(sku);
        line.setQuantity(1); line.setUnitPrice(BigDecimal.TEN); line.setTotalPrice(BigDecimal.TEN); em.persist(line);
        var review = new Review(); review.setUser(u); review.setOrderItem(line); review.setRating((byte) 5); em.persist(review);
        var voucher = new Voucher(); voucher.setCode("SALE"); voucher.setName("Discount"); voucher.setVoucherType("SHOP");
        voucher.setDiscountType(DiscountType.FIXED); voucher.setDiscountValue(BigDecimal.ONE);
        voucher.setStartAt(LocalDateTime.now()); voucher.setEndAt(LocalDateTime.now().plusDays(1)); em.persist(voucher);
        var chat = new Conversation(); chat.setCustomer(u); chat.setShop(shop); em.persist(chat);
        var membership = new ConversationMember(); membership.setConversation(chat); membership.setUser(u); em.persist(membership);
        var msg = new Message(); msg.setSenderMembership(membership); msg.setContent("Hello"); em.persist(msg);
        em.flush(); em.clear();

        mvc.perform(get(API + "summary").with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.months[0].total").value(10)).andExpect(jsonPath("$.products[0].name").value("Pods"));
        mvc.perform(get(API + "orders?q=a22").with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].code").value("A22"));
        mvc.perform(get(API + "orders/" + order.getId()).with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].name").value("Pods")).andExpect(jsonPath("$.shipments[0].shop").value("Shop"));
        mvc.perform(get(API + "reviews?rating=5").with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.distribution[0].count").value(1));
        mvc.perform(get(API + "promotions").with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].code").value("SALE"));
        mvc.perform(get(API + "users?q=an").with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("An")).andExpect(jsonPath("$.items[0].passwordHash").doesNotExist());
        mvc.perform(get(API + "users/" + u.getId()).with(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders").value(1)).andExpect(jsonPath("$.parcels.completed").value(1))
                .andExpect(jsonPath("$.parcels.completedAmount").value(10))
                .andExpect(jsonPath("$.recent[0].parcel").value("A22-B"))
                .andExpect(jsonPath("$.shop.products").value(1)).andExpect(jsonPath("$.shop.orders").value(1))
                .andExpect(jsonPath("$.person.passwordHash").doesNotExist());
        mvc.perform(get(API + "chat").with(user)).andExpect(jsonPath("$.items[0].id").value(chat.getId()));
        mvc.perform(get(API + "chat/" + chat.getId()).with(user)).andExpect(jsonPath("$.items[0].mine").value(true));
        mvc.perform(get(API + "chat/" + chat.getId()).with(role(u.getId() + 1, "ADMIN"))).andExpect(status().isNotFound());
    }
}
