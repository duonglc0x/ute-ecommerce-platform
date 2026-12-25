package com.ute.utecommerce;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerAccountTests {
    private static final String BASE = "/api/customer";
    private static final String ADDRESS = """
            {"receiverName":"Minh","receiverPhone":"0901234567","province":"HCM",
             "ward":"Linh Chieu","addressDetail":"1 Vo Van Ngan","isDefault":true}
            """;
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired ObjectMapper json;
    private User buyer;
    private User other;

    @BeforeEach
    void setUp() {
        buyer = buyer("buyer");
        other = buyer("other");
    }

    private User buyer(String name) {
        var user = new User();
        user.setEmail(name+"@example.test");
        user.setFullName(name);
        user.setPasswordHash("unused");
        em.persist(user);
        return user;
    }

    private RequestPostProcessor actor(User user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user.getId(),null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    private long create() throws Exception {
        var response = mvc.perform(post(BASE+"/addresses").with(actor(buyer))
                .contentType("application/json").content(ADDRESS)).andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(true)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("id").asLong();
    }

    @Test
    void addressesAreScopedAndDefaultMoves() throws Exception {
        String path = BASE + "/addresses";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        long first = create();
        long second = create();
        mvc.perform(put(path+"/"+first).with(actor(other)).contentType("application/json").content(ADDRESS))
                .andExpect(status().isNotFound());
        mvc.perform(delete(path+"/"+second).with(actor(other))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(actor(buyer))).andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[1].isDefault").value(false));
        mvc.perform(delete(path+"/"+second).with(actor(buyer))).andExpect(status().isNoContent());
        mvc.perform(get(path).with(actor(buyer))).andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[0].isDefault").value(true));
    }

    @Test
    void notificationReadOperationsBelongToCustomer() throws Exception {
        String path = BASE+"/notifications";
        Notification n = new Notification();
        n.setTitle("Order");
        n.setUser(buyer);
        n.setType("ORDER");
        em.persist(n);
        mvc.perform(put(path+"/"+n.getId()+"/read").with(actor(other))).andExpect(status().isNotFound());
        mvc.perform(put(path+"/read-all").with(actor(other))).andExpect(status().isNoContent());
        mvc.perform(get(path).with(actor(buyer))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(put(path+"/read-all").with(actor(buyer))).andExpect(status().isNoContent());
        mvc.perform(get(path).with(actor(buyer)).param("unread","true"))
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void onlyOwnerCanSeeOrdersAndReceiver() throws Exception {
        var order = new Order();
        order.setUser(buyer);
        order.setOrderCode("UTE-100");
        order.setReceiverName("An");
        order.setReceiverPhone("0901234567");
        order.setProvince("HCM");
        order.setWard("A");
        order.setAddressDetail("B");
        order.setPaymentMethod("COD");
        order.setSubtotal(BigDecimal.TEN);
        order.setTotalAmount(BigDecimal.TEN);
        em.persist(order);
        var shop = new Shop();
        shop.setName("Audio");
        shop.setSlug("audio");
        shop.setOwner(other);
        em.persist(shop);
        var parcel = new ShopOrder();
        parcel.setOrder(order);
        parcel.setShop(shop);
        parcel.setShopOrderCode("U1");
        parcel.setSubtotal(BigDecimal.TEN);
        parcel.setTotalAmount(BigDecimal.TEN);
        em.persist(parcel);
        em.flush();
        em.clear();
        String path = BASE + "/orders";
        mvc.perform(get(path).with(actor(buyer)).param("q","ute-10").param("status","PENDING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].shops[0].shopName").value("Audio"));
        mvc.perform(get(path).with(actor(other))).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(path+"/"+order.getId()).with(actor(other))).andExpect(status().isNotFound());
        mvc.perform(get(path+"/"+order.getId()).with(actor(buyer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery.receiverName").value("An"));
    }
}
