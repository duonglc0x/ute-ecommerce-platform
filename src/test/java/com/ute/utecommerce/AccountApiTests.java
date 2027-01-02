package com.ute.utecommerce;

import com.ute.utecommerce.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AccountApiTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired AuditLogRepository logs;
    @Autowired RoleRepository roles;
    @Autowired UserRoleRepository grants;
    @MockitoBean JavaMailSender mail;

    private ResultActions auth(String route, String body) throws Exception {
        return mvc.perform(post("/api/auth/" + route).contentType("application/json").content(body));
    }

    private String otp() {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(message.capture());
        return message.getValue().getText().replaceAll("[^0-9]", "").substring(0,6);
    }

    private String field(ResultActions result, String name) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get(name).asString();
    }

    private ResultActions me(String jwt) throws Exception {
        return mvc.perform(get("/api/account").header("Authorization", "Bearer " + jwt));
    }

    @Test
    void lifecycle() throws Exception {
        String email = "{\"email\":\"a@example.org\"";
        String login = email + ",\"password\":\"password123\"}";
        auth("register", email + ",\"password\":\"password123\",\"fullName\":\"Anh\"}").andExpect(status().isOk());
        auth("login", login).andExpect(status().isUnauthorized());
        String code = otp();
        String verifyBody = email + ",\"otp\":\"" + code + "\"}";
        auth("verify", verifyBody).andExpect(status().isOk());
        auth("verify", verifyBody).andExpect(status().isBadRequest());
        var pair = auth("login", login);
        String jwt = field(pair, "accessToken");
        me(jwt).andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        me(jwt + "bogus").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(get("/api/admin/users").header("Authorization","Bearer " + jwt))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isNotEmpty());
        String refresh = "{\"refreshToken\":\"" + field(pair,"refreshToken") + "\"}";
        String next = field(auth("refresh",refresh),"accessToken");
        auth("refresh",refresh).andExpect(status().isUnauthorized());
        me(jwt).andExpect(status().isUnauthorized());
        auth("forgot-password",email + "}").andExpect(status().isOk());
        auth("reset-password",email + ",\"otp\":\"" + otp() + "\",\"newPassword\":\"another1234\"}")
                .andExpect(status().isOk());
        me(next).andExpect(status().isUnauthorized());
        auth("login",login).andExpect(status().isUnauthorized());
        String current = field(auth("login",login.replace("password123","another1234")),"accessToken");
        mvc.perform(post("/api/auth/logout").header("Authorization","Bearer " + current)).andExpect(status().isOk());
        me(current).andExpect(status().isUnauthorized());
    }

    @Test
    void injectedManagerOrAdminGrantsAreIgnoredOnRegistrationAndProfileUpdate() throws Exception {
        var login = "{\"email\":\"least@example.org\",\"password\":\"welcome-123\"}";
        var fields = "\"fullName\":\"Khách hàng\",\"roles\":[\"MANAGER\",\"ADMIN\"],\"role\":\"ADMIN\"}";
        auth("register", login.replace("}", "," + fields)).andExpect(status().isOk());
        auth("verify","{\"email\":\"least@example.org\",\"otp\":\"" + otp() + "\"}").andExpect(status().isOk());
        var token = field(auth("login", login), "accessToken");
        mvc.perform(put("/api/account").header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{" + fields)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roles.length()").value(1)).andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));
        mvc.perform(get("/api/manager/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidBearerDoesNotBlockPublicCatalogOrExposeProtectedData() throws Exception {
        mvc.perform(get("/api/catalog/options").header("Authorization", "Bearer invalid"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/notifications").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void anonymousDenied() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/account")).andExpect(status().isUnauthorized());
    }

    @Test
    void otpLimitAndResendCooldown() throws Exception {
        String email = "{\"email\":\"limit@example.org\"";
        auth("register", email + ",\"password\":\"password123\",\"fullName\":\"Lan\"}").andExpect(status().isOk());
        String valid = otp();
        auth("resend", email + "}").andExpect(status().isOk());
        verify(mail, times(1)).send(any(SimpleMailMessage.class));
        String wrong = valid.equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            auth("verify", email + ",\"otp\":\"" + wrong + "\"}").andExpect(status().isBadRequest());
        }
        auth("verify", email + ",\"otp\":\"" + valid + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void adminChanges() throws Exception {
        String login = "{\"email\":\"b@example.org\",\"password\":\"password123\"}";
        auth("register",login.replace("}",",\"fullName\":\"Binh\"}")).andExpect(status().isOk());
        auth("verify","{\"email\":\"b@example.org\",\"otp\":\"" + otp() + "\"}").andExpect(status().isOk());
        String jwt = field(auth("login",login),"accessToken");
        Long id = users.findByEmail("b@example.org").orElseThrow().getId();
        var admin = new com.ute.utecommerce.entity.User();
        admin.setEmail("admin@example.org");
        admin.setFullName("Admin");
        admin.setPasswordHash("disabled");
        admin.setStatus(com.ute.utecommerce.constant.UserStatus.ACTIVE);
        admin.setEmailVerified(true);
        users.save(admin);
        var role = new com.ute.utecommerce.entity.Role();
        role.setName("ADMIN");
        var grant = new com.ute.utecommerce.entity.UserRole();
        grant.setUser(admin);
        grant.setRole(roles.save(role));
        grants.save(grant);
        var principal = org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                admin.getId(),null,org.springframework.security.core.authority.AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
        var asAdmin = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(principal);
        String legacy = "/api/admin/users/" + id;
        String url = "/api/admin/console/users/" + id;
        for (String roleName : java.util.List.of("SELLER", "ADMIN")) {
            mvc.perform(put(legacy + "/roles").with(asAdmin).contentType("application/json")
                    .content("{\"roles\":[\"" + roleName + "\"]}")).andExpect(status().is4xxClientError());
        }
        mvc.perform(put(legacy + "/status").with(asAdmin).contentType("application/json")
                .content("{\"status\":\"BANNED\"}")).andExpect(status().is4xxClientError());
        mvc.perform(post(url + "/grant-manager").with(asAdmin)).andExpect(status().isNoContent());
        me(jwt).andExpect(status().isUnauthorized());
        var managed = field(auth("login",login), "accessToken");
        me(managed).andExpect(status().isOk()).andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.roles",org.hamcrest.Matchers.containsInAnyOrder("CUSTOMER","MANAGER")));
        mvc.perform(post(url + "/ban").with(asAdmin).contentType("application/json")
                .content("{\"reason\":\"Vi phạm quy định\"}")).andExpect(status().isNoContent());
        auth("login",login).andExpect(status().isUnauthorized());
        org.junit.jupiter.api.Assertions.assertEquals(2,logs.count());
    }
}
