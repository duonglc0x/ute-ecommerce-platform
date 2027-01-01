package com.ute.utecommerce;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:products;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
@AutoConfigureMockMvc
class StitchPagesTests {
    @Autowired MockMvc mvc;

    // Page shells are public. Account and management data are fetched separately with a JWT.
    @ParameterizedTest
    @CsvSource({
            "/, home", "/products?q=audio, catalog", "/products?categoryId=1, catalog", "/products/1, catalog",
            "/promotions, promotions", "/about, about", "/contact, contact",
            "/login, auth", "/register, auth", "/verify, auth", "/forgot-password, auth", "/reset-password, auth",
            "/cart, cart", "/checkout, checkout", "/order-success, order-success",
            "/account, account", "/account/addresses, account", "/account/orders, account",
            "/account/messages, messages",
            "/account/orders/1, account", "/account/wishlist, favorites", "/account/notifications, account",
            "/manager, admin/manager", "/manager/shops, admin/manager", "/manager/products, admin/manager",
            "/manager/reviews, admin/manager", "/manager/orders, admin/manager", "/manager/audit-logs, admin/manager",
            "/manager/shipments, admin/manager", "/manager/cancellations, admin/manager",
            "/seller/register, seller-register", "/shops/goc-ban-hoc, catalog",
            "/manage, admin/manage", "/admin, admin/dashboard", "/admin/orders, admin/dashboard",
            "/admin/orders/1, admin/dashboard", "/admin/users, admin/dashboard", "/admin/promotions, admin/dashboard",
            "/admin/reviews, admin/dashboard", "/admin/chat, admin/dashboard", "/admin/reports, admin/dashboard",
            "/admin/banners, admin/dashboard", "/admin/commissions, admin/dashboard", "/admin/audit-logs, admin/dashboard"
    })
    void rendersPage(String route, String template) throws Exception {
        mvc.perform(get(route))
                .andExpect(status().isOk())
                .andExpect(view().name(template))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
    }

    @ParameterizedTest
    @CsvSource({
            "/cart, sh-next, sh-checkout",
            "/checkout, sh-submit, sh-cart",
            "/order-success, sh-receipt, sh-checkout",
            "/account/wishlist, favorite-card, ac-profile",
            "/account, ac-profile, favorite-card"
    })
    void rendersSharedLayoutAndOnlyTheRequestedControls(String route, String included, String excluded) throws Exception {
        mvc.perform(get(route))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"ute-head\"")))
                .andExpect(content().string(containsString("class=\"ute-foot\"")))
                .andExpect(content().string(containsString("id=\"" + included + "\"")))
                .andExpect(content().string(not(containsString("id=\"" + excluded + "\""))));
    }
}
