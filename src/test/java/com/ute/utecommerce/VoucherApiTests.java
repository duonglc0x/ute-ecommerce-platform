package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.dto.Vouchers.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.VoucherUsageRepository;
import com.ute.utecommerce.service.VoucherManagementService;
import com.ute.utecommerce.service.VoucherService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static java.math.BigDecimal.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VoucherApiTests {
    @Autowired VoucherManagementService management;
    @Autowired VoucherService pricing;
    @Autowired VoucherUsageRepository usages;
    @Autowired EntityManager em;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    private static final String SELLER = "/api/seller/vouchers";
    private static final String ADMIN = "/api/admin/vouchers";
    private static final String CUSTOMER = "/api/customer/vouchers/available";
    private final LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).withNano(0);
    private User buyer;
    private Product first, second;
    private Long seller, other, shop;
    private List<Group> groups;

    private User user() {
        var user = new User();
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setPasswordHash("unused");
        user.setFullName("Buyer");
        em.persist(user);
        return user;
    }

    private Product product() {
        var shop = new Shop();
        shop.setOwner(user());
        shop.setSlug(UUID.randomUUID().toString());
        shop.setName("Shop");
        shop.setStatus(ShopStatus.ACTIVE);
        em.persist(shop);
        var category = new Category();
        category.setName("Clothes");
        category.setSlug(UUID.randomUUID().toString());
        em.persist(category);
        var product = new Product();
        product.setName("Shirt");
        product.setSlug(UUID.randomUUID().toString());
        product.setShop(shop);
        product.setCategory(category);
        product.setStatus(ProductStatus.ACTIVE);
        product.setApprovalStatus(ApprovalStatus.APPROVED);
        em.persist(product);
        return product;
    }

    private Group group(Product p, long lineId, int amount) {
        var price = valueOf(amount);
        var row = new Item(lineId,p.getId(),lineId,p.getName(),"M","SKU",null,1,price,price,1);
        return new Group(p.getShop().getId(),"Shop",List.of(row),"STANDARD","",price,
                valueOf(30000),ZERO,valueOf(amount + 30000));
    }

    @BeforeEach
    void setup() {
        buyer = user();
        first = product();
        second = product();
        seller = first.getShop().getOwner().getId();
        other = second.getShop().getOwner().getId();
        shop = first.getShop().getId();
        groups = List.of(group(first,10L,500000), group(second,20L,300000));
    }

    private Edit edit(String code, List<Long> ids) {
        return new Edit(code,"Promo",DiscountType.PERCENT,TEN,valueOf(100000),ZERO,null,1,
                now.minusDays(1),now.plusDays(1),"ACTIVE",ids);
    }

    private RequestPostProcessor as(Long id, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id,null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void managementProductSelectionFilteringAndVisibility() throws Exception {
        var body = json.writeValueAsBytes(edit(" abc ",List.of(first.getId())));
        var result = mvc.perform(post(SELLER).with(as(seller,"SELLER")).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("ABC"))
                .andExpect(jsonPath("$.shopId").value(shop))
                .andExpect(jsonPath("$.productIds[0]").value(first.getId())).andReturn();
        var id = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        var path = SELLER + "/" + id;
        mvc.perform(get(SELLER+"?q=ab&status=ACTIVE").with(as(seller,"SELLER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(ADMIN).with(as(buyer.getId(),"ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(CUSTOMER + "?shopId=" + shop).with(as(buyer.getId(),"CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("ABC"));
        mvc.perform(put(path).with(as(seller,"SELLER")).contentType("application/json")
                .content(json.writeValueAsBytes(edit("abc",List.of()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.productIds.length()").value(0));
        mvc.perform(patch(path + "/status").with(as(seller,"SELLER")).contentType("application/json")
                .content("{\"status\":\"INACTIVE\"}")).andExpect(status().isOk());
        mvc.perform(get(CUSTOMER + "?shopId=" + shop).with(as(buyer.getId(),"CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void managementUsesAuthorizedScopeForDetailEditsAndHistory() throws Exception {
        var edit = edit("SHOP",List.of(first.getId()));
        var v = management.save("seller",seller,null,edit);
        var path = SELLER + "/" + v.id();
        var body = json.writeValueAsBytes(edit);
        mvc.perform(get(path).with(as(other,"SELLER"))).andExpect(status().isNotFound());
        mvc.perform(get(path + "/usages").with(as(other,"SELLER"))).andExpect(status().isNotFound());
        mvc.perform(put(path).with(as(other,"SELLER")).contentType("application/json").content(body))
                .andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/" + v.id()).with(as(buyer.getId(),"ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(as(buyer.getId(),"CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post(SELLER).with(as(other,"SELLER")).contentType("application/json")
                .content(json.writeValueAsBytes(edit("OTHER",List.of(first.getId())))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void multiShopOrderDiscountsAreCalculatedOnRemainingEligibleLinesOnly() {
        management.save("seller",seller,null,edit("SHOP10",List.of(first.getId())));
        management.save("admin",buyer.getId(),null,edit("UTE10",List.of()));
        var p = pricing.price(buyer.getId(),groups," ute10 ",Map.of(shop,"shop10"),false);
        assertThat(p.applied()).hasSize(2);
        assertThat(p.lineDiscounts().get(10L)).isEqualByComparingTo("50000");
        var platform = p.applied().get(1);
        assertThat(platform.discountAmount()).isEqualByComparingTo("75000");
        assertThat(platform.allocations().get(shop)).isEqualByComparingTo("45000");
        assertThat(platform.allocations().get(second.getShop().getId())).isEqualByComparingTo("30000");
        assertThat(usages.countByVoucher_IdAndStatus(platform.voucherId(),"APPLIED")).isZero();
        management.save("admin",buyer.getId(),platform.voucherId(),edit("UTE10",List.of(first.getId())));
        p = pricing.price(buyer.getId(),groups,"UTE10",Map.of(shop,"SHOP10"),true);
        assertThat(p.applied().get(1).discountAmount()).isEqualByComparingTo("45000");
    }

    @ParameterizedTest
    @ValueSource(strings={"missing","inactive","future","expired","shop","product","minimum","duplicate"})
    void invalidCodesAreRejected(String reason) {
        var row = management.save("seller",seller,null,edit("CHEAP",List.of(first.getId())));
        var v = em.find(Voucher.class,row.id());
        var codes = new HashMap<Long,String>();
        codes.put(shop,"CHEAP");
        switch (reason) {
            case "missing" -> codes.put(shop,"UNKNOWN");
            case "inactive" -> v.setStatus("INACTIVE");
            case "future" -> v.setStartAt(now.plusHours(1));
            case "expired" -> v.setEndAt(now.minusHours(1));
            case "shop" -> { codes.clear(); codes.put(second.getShop().getId(),"CHEAP"); }
            case "product" -> groups = List.of(new Group(shop,"Shop",groups.get(1).items(),"STANDARD","",
                    valueOf(300000),valueOf(30000),ZERO,valueOf(330000)));
            case "minimum" -> v.setMinOrderValue(valueOf(500001));
            case "duplicate" -> codes.put(second.getShop().getId()," cheap ");
        }
        assertThatThrownBy(() -> pricing.price(buyer.getId(),groups,null,codes,false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    private Order order() {
        var order = new Order();
        order.setOrderCode("ORDER1");
        order.setUser(buyer);
        order.setReceiverName("An");
        order.setReceiverPhone("0900000000");
        order.setProvince("HCM");
        order.setWard("Ward");
        order.setAddressDetail("Detail");
        order.setPaymentMethod("COD");
        order.setSubtotal(valueOf(800000));
        order.setShippingFee(valueOf(60000));
        order.setDiscountAmount(valueOf(125000));
        order.setTotalAmount(valueOf(735000));
        em.persist(order);
        return order;
    }

    private ShopOrder parcel(Order order, Shop shop, int subtotal, int shopDiscount, int platformDiscount) {
        var p = new ShopOrder();
        p.setOrder(order);
        p.setShopOrderCode("SHOP" + shop.getId());
        p.setShop(shop);
        p.setSubtotal(valueOf(subtotal));
        p.setShippingFee(valueOf(30000));
        p.setShopDiscount(valueOf(shopDiscount));
        p.setPlatformDiscount(valueOf(platformDiscount));
        p.setTotalAmount(valueOf(subtotal + 30000 - shopDiscount - platformDiscount));
        em.persist(p);
        return p;
    }

    @Test
    void quotasAndHistoryFollowPartialThenFullCancellation() throws Exception {
        var shopView = management.save("seller",seller,null,edit("SHOP10",List.of()));
        var platform = management.save("admin",buyer.getId(),null,edit("UTE10",List.of()));
        em.find(Voucher.class,platform.id()).setUsageLimit(1);
        var result = pricing.price(buyer.getId(),groups,"UTE10",Map.of(shop,"SHOP10"),true);
        var order = order();
        var a = parcel(order,first.getShop(),500000,50000,45000);
        var b = parcel(order,second.getShop(),300000,0,30000);
        var parcels = List.of(a,b);
        pricing.recordUsages(order,parcels,result.applied());
        em.flush();
        assertThat(management.available(buyer.getId(),shop)).isEmpty();
        assertThat(management.available(other,shop)).hasSize(1);
        assertThat(management.available(other,null)).noneMatch(v -> v.id().equals(platform.id()));
        assertThatThrownBy(() -> pricing.price(other,groups,"UTE10",Map.of(),false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("đã hết lượt");
        assertThatThrownBy(() -> pricing.price(buyer.getId(),groups,null,Map.of(shop,"SHOP10"),false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Bạn đã sử dụng");
        mvc.perform(get(SELLER + "/" + shopView.id() + "/usages").with(as(seller,"SELLER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].shopOrderCode").value(a.getShopOrderCode()));
        a.setStatus(ShopOrderStatus.CANCELLED);
        pricing.releaseCancelled(order,parcels);
        assertThat(management.get("admin",buyer.getId(),platform.id()).usedCount()).isOne();
        assertThat(management.get("seller",seller,shopView.id()).usedCount()).isZero();
        b.setStatus(ShopOrderStatus.CANCELLED);
        pricing.releaseCancelled(order,parcels);
        pricing.releaseCancelled(order,parcels);
        assertThat(management.get("admin",buyer.getId(),platform.id()).usedCount()).isZero();
        assertThat(usages.findByOrder_Id(order.getId())).hasSize(2)
                .allMatch(u -> "RELEASED".equals(u.getStatus()));
    }
}
