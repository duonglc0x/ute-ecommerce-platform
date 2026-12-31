package com.ute.utecommerce;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:shops;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
class ShopApiTests {
    private static final String APPLY = "/api/customer/shop-applications";
    private static final String MINE = APPLY + "/me";
    private static final String SELLER = "/api/seller/shop";
    private static final String MODERATE = "/api/manager/shops/";
    private static final String INPUT = """
            {"name":"Điện Máy Dưỡng Store", "description":"Điện tử", "phone":"0901234567", "address":"123 Đường số 1",
             "termsAccepted":true, "status":"ACTIVE", "ownerId":999999, "logoPublicId":"fake", "logoUrl":"https://fake.test/",
             "bankName":"Ngân hàng mẫu", "accountNumber":"0023456789", "accountHolder":"LE CHAU DUONG"}
            """;

    @Autowired MockMvc mvc;
    @Autowired ShopRepository shops;
    @Autowired RoleRepository roles;
    @Autowired UserRoleRepository grants;
    @Autowired UserRepository users;
    @Autowired AuditLogRepository logs;
    @Autowired NotificationRepository notifications;
    @Autowired ShopBankAccountRepository accounts;
    private Long buyer, other, manager;

    private Role role(String name) {
        return roles.findByName(name).orElseGet(() -> {
            var role = new Role();
            role.setName(name);
            return roles.save(role);
        });
    }

    private Long createUser(String role) {
        var user = new User();
        user.setFullName("Nguyễn An");
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setPasswordHash("unused");
        user.setEmailVerified(true);
        user.setStatus(UserStatus.ACTIVE);
        var grant = new UserRole();
        grant.setUser(users.save(user));
        grant.setRole(role(role));
        grants.save(grant);
        return user.getId();
    }

    @BeforeEach
    void setUp() {
        buyer = createUser("CUSTOMER");
        other = createUser("CUSTOMER");
        manager = createUser("MANAGER");
        role("SELLER");
    }

    private RequestPostProcessor as(Long id, String role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(id, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private ResultActions apply(Long id, String input) throws Exception {
        return mvc.perform(post(APPLY).with(as(id, "CUSTOMER")).contentType("application/json").content(input));
    }

    private Shop mine(Long id) {
        return shops.findByOwner_Id(id).orElseThrow();
    }

    private ResultActions decide(Long actor, String role, Long id, String operation, String reason) throws Exception {
        var request = post(MODERATE + id + "/" + operation).with(as(actor, role));
        if (reason != null) request.contentType("application/json").content("{\"reason\":\"" + reason + "\"}");
        return mvc.perform(request);
    }

    private ResultActions moderate(Long id, String operation, String reason) throws Exception {
        return decide(manager, "MANAGER", id, operation, reason);
    }

    @Test
    void pendingAndRejectedApplicationsBelongToAuthenticatedCustomerOnly() throws Exception {
        mvc.perform(get(MINE).with(as(buyer, "CUSTOMER"))).andExpect(status().isNoContent());
        apply(buyer, INPUT).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.accountNumber").value("0023456789")).andExpect(jsonPath("$.logoUrl").isEmpty());
        var shop = mine(buyer);
        var id = shop.getId();
        assertThat(shop.getLogoPublicId()).isNull();
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "SELLER")).isFalse();
        mvc.perform(get(MINE).with(as(other, "CUSTOMER"))).andExpect(status().isNoContent());
        apply(buyer, INPUT).andExpect(status().isConflict());
        decide(buyer, "CUSTOMER", id, "approve", null).andExpect(status().isForbidden());
        moderate(id, "suspend", "Không hợp lệ").andExpect(status().isConflict());
        moderate(id, "reject", " ").andExpect(status().isBadRequest());
        moderate(id, "reject", "Sai địa chỉ").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.accountNumber").doesNotExist());
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "SELLER")).isFalse();
        moderate(id, "approve", null).andExpect(status().isConflict());
        var correction = INPUT.replace("123 Đường số 1", "321 Đường số 2");
        mvc.perform(put(MINE).with(as(other, "CUSTOMER")).contentType("application/json").content(correction))
                .andExpect(status().isNotFound());
        mvc.perform(put(MINE).with(as(buyer, "CUSTOMER")).contentType("application/json").content(correction))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Sai địa chỉ"));
        mvc.perform(post(MINE + "/resubmit").with(as(buyer, "CUSTOMER")).contentType("application/json").content(correction))
                .andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.address").value("321 Đường số 2"))
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.rejectionReason").isEmpty());
        var history = logs.findByEntityTypeAndEntityId("SHOP", id, Pageable.unpaged()).getContent();
        assertThat(history).extracting(AuditLog::getAction).containsExactlyInAnyOrder(
                "SHOP_REGISTERED", "SHOP_REJECTED", "SHOP_UPDATED", "SHOP_RESUBMITTED");
        assertThat(history).extracting(AuditLog::getNewData).allMatch(value -> !value.toString().contains("0023456789"));
    }

    @Test
    void managerWithCustomerRoleCannotApproveOwnApplication() throws Exception {
        var grant = new UserRole();
        grant.setUser(users.findById(buyer).orElseThrow());
        grant.setRole(role("MANAGER"));
        grants.save(grant);
        apply(buyer, INPUT).andExpect(status().isCreated());
        var auth = UsernamePasswordAuthenticationToken.authenticated(buyer, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"), new SimpleGrantedAuthority("ROLE_MANAGER")));
        mvc.perform(post(MODERATE + mine(buyer).getId() + "/approve").with(authentication(auth)))
                .andExpect(status().isForbidden());
        assertThat(mine(buyer).getStatus()).isEqualTo(ShopStatus.PENDING);
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "SELLER")).isFalse();
    }

    @Test
    void approvalKeepsCustomerAndStableUrlAndSuspensionBlocksMutations() throws Exception {
        mvc.perform(multipart(APPLY).file(new MockMultipartFile("logo", "", "application/octet-stream", new byte[0]))
                .with(as(buyer, "CUSTOMER")).param("name", "Thời Trang Đẹp")
                .param("phone", "+84901234567").param("address", "Quận 1").param("termsAccepted", "true")
                .param("ownerId", other.toString()).param("status", "ACTIVE").param("bannerPublicId", "fake"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.slug").value("thoi-trang-dep"));
        var id = mine(buyer).getId();
        decide(createUser("ADMIN"), "ADMIN", id, "approve", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        moderate(id, "approve", null).andExpect(status().isConflict());
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "CUSTOMER")).isTrue();
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "SELLER")).isTrue();
        mvc.perform(get(SELLER).with(as(buyer, "SELLER"))).andExpect(jsonPath("$.id").value(id));
        mvc.perform(put(SELLER).with(as(other, "SELLER")).contentType("application/json").content(INPUT))
                .andExpect(status().isNotFound());
        mvc.perform(multipart(HttpMethod.PUT, SELLER).with(as(buyer, "SELLER")).param("name", "Tên mới")
                .param("phone", "0901234567").param("address", "Hà Nội").param("ownerId", other.toString())
                .param("status", "SUSPENDED").param("rejectionReason", "fake").param("bankName", "VCB")
                .param("accountNumber", "123456789").param("accountHolder", "NGUYEN AN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.slug").value("thoi-trang-dep"))
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.rejectionReason").isEmpty())
                .andExpect(jsonPath("$.accountNumber").value("123456789"));
        assertThat(mine(buyer).getName()).isEqualTo("Tên mới");
        mvc.perform(put(SELLER).with(as(buyer, "SELLER")).contentType("application/json").content(INPUT))
                .andExpect(jsonPath("$.accountNumber").value("0023456789"));
        assertThat(accounts.findByShop_IdOrderByIsDefaultDescIdAsc(id)).hasSize(2);
        assertThat(accounts.findByShop_IdAndIsDefaultTrue(id)).extracting(ShopBankAccount::getAccountNumber)
                .containsExactly("0023456789");
        moderate(id, "suspend", "").andExpect(status().isBadRequest());
        moderate(id, "suspend", "Vi phạm").andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(get(SELLER).with(as(buyer, "SELLER"))).andExpect(jsonPath("$.rejectionReason").value("Vi phạm"));
        mvc.perform(put(SELLER).with(as(buyer, "SELLER")).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        apply(buyer, INPUT).andExpect(status().isConflict());
        moderate(id, "reactivate", null).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.rejectionReason").isEmpty());
        assertThat(grants.findByUser_Id(buyer)).hasSize(2);
        assertThat(notifications.findByUser_IdOrderByCreatedAtDescIdDesc(buyer, Pageable.unpaged()).getContent())
                .extracting(Notification::getType)
                .containsExactlyInAnyOrder("SHOP_REGISTERED", "SHOP_APPROVED", "SHOP_SUSPENDED", "SHOP_REACTIVATED");
    }

    @Test
    void validatesTextConsentBankDataAndMediaAndRollsBackFailedUpload() throws Exception {
        for (var json : List.of(INPUT.replace("Điện Máy Dưỡng Store", "   "), INPUT.replace("0901234567", "123"),
                INPUT.replace("123 Đường số 1", "A"), INPUT.replace("Điện tử", "<script>"),
                INPUT.replace("true", "false"), INPUT.replace("LE CHAU DUONG", ""), INPUT.replace("0023456789", "ABC"))) {
            apply(buyer, json).andExpect(status().isBadRequest());
        }
        var valid = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
        for (var bytes : List.of(new byte[]{1}, valid)) {
            mvc.perform(multipart(APPLY).file(new MockMultipartFile("logo", "file.jpg", "image/jpeg", bytes))
                    .with(as(buyer, "CUSTOMER")).param("name", "Có ảnh").param("phone", "0901234567")
                    .param("address", "Quận 1").param("termsAccepted", "true"))
                    .andExpect(status().is(bytes == valid ? 503 : 400));
        }
        assertThat(shops.existsByOwner_Id(buyer)).isFalse();
    }

    @Test
    void missingSellerRoleOrInactiveOwnerLeavesShopPending() throws Exception {
        apply(buyer, INPUT).andExpect(status().isCreated());
        var id = mine(buyer).getId();
        var seller = role("SELLER");
        try {
            seller.setName("TEMP_DISABLED");
            roles.save(seller);
            moderate(id, "approve", null).andExpect(status().isConflict());
        } finally {
            seller.setName("SELLER");
            roles.save(seller);
        }
        var owner = users.findById(buyer).orElseThrow();
        owner.setEmailVerified(false);
        users.save(owner);
        moderate(id, "approve", null).andExpect(status().isConflict());
        assertThat(mine(buyer).getStatus()).isEqualTo(ShopStatus.PENDING);
        assertThat(grants.existsByUser_IdAndRole_Name(buyer, "SELLER")).isFalse();
        assertThat(logs.findByEntityTypeAndEntityId("SHOP", id, Pageable.unpaged()).getContent())
                .extracting(AuditLog::getAction).containsExactly("SHOP_REGISTERED");
        assertThat(notifications.countByUser_IdAndIsReadFalse(buyer)).isOne();
    }

    @Test
    void concurrentSignupsAndModeratorsCommitOnce() throws Exception {
        Callable<Integer> request = () -> apply(buyer, INPUT).andReturn().getResponse().getStatus();
        assertThat(race(request, request)).containsExactlyInAnyOrder(201, 409);
        var id = mine(buyer).getId();
        var second = createUser("MANAGER");
        assertThat(race(() -> moderate(id, "approve", null).andReturn().getResponse().getStatus(),
                () -> decide(second, "MANAGER", id, "approve", null).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(grants.findByUser_Id(buyer)).hasSize(2);
        assertThat(logs.findByEntityTypeAndEntityId("SHOP", id, Pageable.unpaged()).getContent())
                .extracting(AuditLog::getAction).containsExactlyInAnyOrder("SHOP_REGISTERED", "SHOP_APPROVED");
    }

    @Test
    void simultaneousDifferentOwnersReceiveDistinctSlugs() throws Exception {
        var input = INPUT.replace("Điện Máy Dưỡng Store", "Đồ gỗ Đồng Đăng");
        assertThat(race(() -> apply(buyer, input).andReturn().getResponse().getStatus(),
                () -> apply(other, input).andReturn().getResponse().getStatus())).containsExactly(201, 201);
        assertThat(List.of(mine(buyer).getSlug(), mine(other).getSlug()))
                .containsExactlyInAnyOrder("do-go-dong-dang", "do-go-dong-dang-2");
    }

    private List<Integer> race(Callable<Integer> first, Callable<Integer> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return first.call(); });
            var b = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return second.call(); });
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
        }
    }
}
