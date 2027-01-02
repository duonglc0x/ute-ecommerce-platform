package com.ute.utecommerce;

import com.ute.utecommerce.constant.UserStatus;
import com.ute.utecommerce.dto.Accounts.Tokens;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import com.ute.utecommerce.service.AuditLogService;
import com.ute.utecommerce.service.AuditLogService.OperationCommitted;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:access;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
@RecordApplicationEvents
class ManagerAccessTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository sessions;
    @Autowired UserRoleRepository grants;
    @Autowired RoleRepository roles;
    @Autowired NotificationRepository notifications;
    @Autowired TransactionTemplate transaction;
    @Autowired AuditLogService audit;
    @Autowired ApplicationEvents events;

    private Role ensureRole(String name) {
        return roles.findByName(name).orElseGet(() -> {
            var role = new Role();
            role.setName(name);
            return roles.save(role);
        });
    }

    private User person(String role) {
        var user = new User();
        user.setFullName(role);
        user.setEmail(UUID.randomUUID() + "@example.org");
        user.setEmailVerified(true);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash(encoder.encode("test-only-123"));
        users.save(user);
        var grant = new UserRole();
        grant.setUser(user);
        grant.setRole(ensureRole(role));
        grants.save(grant);
        return user;
    }

    private Tokens login(User user) throws Exception {
        var body = json.writeValueAsBytes(Map.of("email", user.getEmail(), "password", "test-only-123"));
        var response = mvc.perform(post("/api/auth/login").contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readValue(response.getContentAsByteArray(), Tokens.class);
    }

    private static String bearer(Tokens pair) {
        return "Bearer " + pair.accessToken();
    }

    private void checkClaims(Tokens pair, String... expected) {
        var payload = json.readTree(Base64.getUrlDecoder().decode(pair.accessToken().split("\\.")[1]));
        assertThat(json.convertValue(payload.get("roles"), String[].class)).containsExactlyInAnyOrder(expected);
        assertThat(pair.roles()).containsExactlyInAnyOrder(expected);
    }

    @Test
    void expiredSessionRejectsBothAccessAndRotation() throws Exception {
        var user = person("CUSTOMER");
        var pair = login(user);
        transaction.executeWithoutResult(tx -> sessions.findByUser_IdAndRevokedAtIsNull(user.getId())
                .getFirst().setExpiresAt(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).minusMinutes(1)));
        mvc.perform(get("/api/account").header("Authorization", bearer(pair)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("refreshToken", pair.refreshToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiAndAuditScopesRemainSeparateWithRealJwtAndRevocation() throws Exception {
        var manager = person("MANAGER");
        var ops = login(manager);
        checkClaims(ops, "MANAGER");
        var admin = login(person("ADMIN"));
        var seller = login(person("SELLER"));
        var buyer = login(person("CUSTOMER"));
        String dashboard = "/api/manager/dashboard";
        mvc.perform(get(dashboard)).andExpect(status().isUnauthorized());
        for (var allowed : List.of(ops, admin)) {
            mvc.perform(get(dashboard).header("Authorization", bearer(allowed))).andExpect(status().isOk());
        }
        for (var denied : List.of(seller, buyer)) {
            mvc.perform(get(dashboard).header("Authorization", bearer(denied))).andExpect(status().isForbidden());
        }
        for (String url : List.of("/api/admin/users", "/api/admin/audit-logs", "/api/admin/console/summary",
                "/api/admin/console/chat", "/api/chat/conversations", "/api/seller/products", "/api/customer/orders")) {
            mvc.perform(get(url).header("Authorization", bearer(ops))).andExpect(status().isForbidden());
        }
        String permissions = "/api/admin/console/users/" + manager.getId() + "/revoke-manager";
        mvc.perform(post(permissions)
                .header("Authorization",bearer(ops))).andExpect(status().isForbidden());
        mvc.perform(post(permissions)
                .header("Authorization",bearer(admin))).andExpect(status().isNoContent());
        mvc.perform(get(dashboard).header("Authorization",bearer(ops))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/audit-logs?entityType=USER").header("Authorization",bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].action").value("MANAGER_REVOKED"));
        mvc.perform(get("/api/manager/audit-logs").header("Authorization",bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.entityType == 'USER')]").isEmpty());
    }

    @Test
    void approvalRefreshAndSuspensionKeepCurrentServerGrantsAuthoritative() throws Exception {
        ensureRole("SELLER");
        var operator = person("MANAGER");
        var manager = login(operator);
        var buyer = person("CUSTOMER");
        var initial = login(buyer);
        checkClaims(initial, "CUSTOMER");
        String body = """
                {"name":"Điện Máy Dưỡng Store","address":"12 Võ Văn Ngân","phone":"0901234567",
                 "termsAccepted":true,"accountNumber":"01234567890","bankName":"ABC","accountHolder":"AN"}
                """;
        var response = mvc.perform(post("/api/customer/shop-applications").contentType("application/json")
                .content(body).header("Authorization",bearer(initial))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("dien-may-duong-store")).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).get("id").asLong();
        var url = "/api/manager/shops/" + id;
        mvc.perform(get(url).header("Authorization",bearer(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accountNumber").doesNotExist());
        mvc.perform(post(url+"/approve").header("Authorization",bearer(manager))).andExpect(status().isOk());
        mvc.perform(get("/api/seller/shop").header("Authorization",bearer(initial)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        var rotated = mvc.perform(post("/api/auth/refresh").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("refreshToken",initial.refreshToken()))))
                .andExpect(status().isOk()).andReturn().getResponse();
        var pair = json.readValue(rotated.getContentAsByteArray(), Tokens.class);
        checkClaims(pair, "CUSTOMER", "SELLER");
        mvc.perform(get("/api/seller/products").header("Authorization",bearer(pair))).andExpect(status().isOk());
        mvc.perform(post(url+"/suspend").header("Authorization",bearer(manager))
                .contentType("application/json").content("{\"reason\":\"Cần kiểm tra\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/seller/products").header("Authorization",bearer(pair))).andExpect(status().isForbidden());
        mvc.perform(put("/api/seller/shop").contentType("application/json").content(body)
                .header("Authorization",bearer(pair))).andExpect(status().isForbidden());
        mvc.perform(get("/api/customer/shop-applications/me").header("Authorization",bearer(pair)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(get("/api/manager/audit-logs?entityType=SHOP&entityId="+id).header("Authorization",bearer(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].action").value("SHOP_SUSPENDED"));
        var before = events.stream(OperationCommitted.class).count();
        assertThat(before).isEqualTo(3);
        transaction.executeWithoutResult(tx -> {
            audit.record(operator.getId(), "SHOP_REACTIVATED", "SHOP", id, "SUSPENDED", "ACTIVE", null);
            tx.setRollbackOnly();
        });
        assertThat(events.stream(OperationCommitted.class).count()).isEqualTo(before);
        assertThat(notifications.countByUser_IdAndIsReadFalse(buyer.getId())).isEqualTo(3);
    }

    @Test
    void adminBanRestoresStatusButNeverRevivesTokens() throws Exception {
        var actor = person("ADMIN");
        var admin = bearer(login(actor));
        var target = person("CUSTOMER");
        var session = login(target);
        var url = "/api/admin/console/users/" + target.getId();
        String reason = "{\"reason\":\"Vi phạm quy định\"}";
        mvc.perform(post("/api/admin/console/users/" + actor.getId() + "/ban").header("Authorization",admin)
                .contentType("application/json").content(reason)).andExpect(status().isForbidden());
        for (var account : List.of(target, person("SELLER"), person("MANAGER"))) {
            var token = bearer(login(account));
            mvc.perform(get(url).header("Authorization",token)).andExpect(status().isForbidden());
            mvc.perform(post(url + "/ban").header("Authorization",token)
                    .contentType("application/json").content(reason)).andExpect(status().isForbidden());
        }
        mvc.perform(post(url + "/ban").header("Authorization",admin)
                .contentType("application/json").content("{\"reason\":\"   \"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url + "/ban").header("Authorization",admin)
                .contentType("application/json").content(reason)).andExpect(status().isNoContent());
        mvc.perform(get("/api/account").header("Authorization",bearer(session))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("email", target.getEmail(), "password", "test-only-123"))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.person.status").value("BANNED"))
                .andExpect(jsonPath("$.history[0].action").value("USER_BANNED"))
                .andExpect(jsonPath("$.history[0].reason").value("Vi phạm quy định"))
                .andExpect(jsonPath("$.parcels.completedAmount").value(0));
        mvc.perform(post(url + "/unban").header("Authorization",admin)).andExpect(status().isNoContent());
        mvc.perform(get("/api/account").header("Authorization",bearer(session))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("refreshToken",session.refreshToken()))))
                .andExpect(status().isUnauthorized());
        checkClaims(login(target), "CUSTOMER");
        var legacy = person("CUSTOMER");
        legacy.setStatus(UserStatus.BANNED);
        users.save(legacy);
        mvc.perform(post("/api/admin/console/users/" + legacy.getId() + "/unban").header("Authorization", admin))
                .andExpect(status().isConflict());
        assertThat(users.findById(legacy.getId()).orElseThrow().getStatus()).isEqualTo(UserStatus.BANNED);
        for (UserStatus original : List.of(UserStatus.PENDING, UserStatus.INACTIVE)) {
            var pending = person("CUSTOMER");
            pending.setEmailVerified(original != UserStatus.PENDING);
            pending.setStatus(original);
            users.save(pending);
            var path = "/api/admin/console/users/" + pending.getId();
            mvc.perform(post(path + "/ban").header("Authorization",admin)
                    .contentType("application/json").content(reason)).andExpect(status().isNoContent());
            mvc.perform(post(path + "/unban").header("Authorization",admin)).andExpect(status().isNoContent());
            assertThat(users.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(original);
        }
    }

    @Test
    void grantAndRevokeAffectOnlyManagerAndProtectTheLastAdmin() throws Exception {
        var actor = person("ADMIN");
        var admin = bearer(login(actor));
        var buyer = person("CUSTOMER");
        buyer.setPhone("0912345001");
        users.save(buyer);
        var seller = new UserRole();
        seller.setUser(buyer);
        seller.setRole(ensureRole("SELLER"));
        grants.save(seller);
        String base = "/api/admin/console/users";
        String path = base + "/" + buyer.getId();
        mvc.perform(post(base + "/" + actor.getId() + "/grant-manager").header("Authorization",admin))
                .andExpect(status().isForbidden());
        mvc.perform(post(path + "/grant-manager").header("Authorization",admin)).andExpect(status().isNoContent());
        mvc.perform(post(path + "/grant-manager").header("Authorization",admin)).andExpect(status().isConflict());
        var managed = login(buyer);
        checkClaims(managed, "CUSTOMER", "SELLER", "MANAGER");
        mvc.perform(get("/api/manager/dashboard").header("Authorization",bearer(managed))).andExpect(status().isOk());
        mvc.perform(get(base).param("q",buyer.getPhone()).param("role","MANAGER").param("status","ACTIVE")
                .param("sort","name").param("from","2020-01-01").param("to","2099-12-31")
                .header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].roles.length()").value(3))
                .andExpect(jsonPath("$.counts.total").value((int)users.count()));
        mvc.perform(get(base + "?from=2027-02-02&to=2027-02-01").header("Authorization",admin))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path + "/revoke-manager").header("Authorization",admin)).andExpect(status().isNoContent());
        mvc.perform(get("/api/manager/dashboard").header("Authorization",bearer(managed))).andExpect(status().isUnauthorized());
        checkClaims(login(buyer), "CUSTOMER", "SELLER");
        var other = person("ADMIN");
        String reason = "{\"reason\":\"Chuyển công tác\"}";
        var oldAdmin = bearer(login(other));
        mvc.perform(post(base + "/" + other.getId() + "/ban").header("Authorization",admin)
                .contentType("application/json").content(reason)).andExpect(status().isNoContent());
        mvc.perform(post(base + "/" + actor.getId() + "/ban").header("Authorization",oldAdmin)
                .contentType("application/json").content(reason)).andExpect(status().isUnauthorized());
        assertThat(users.findById(actor.getId()).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
    }
}
