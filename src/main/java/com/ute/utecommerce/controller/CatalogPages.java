package com.ute.utecommerce.controller;

import org.springframework.stereotype.Controller;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@lombok.RequiredArgsConstructor
public class CatalogPages {
    private final com.ute.utecommerce.service.BannerService banners;

    @GetMapping("/")
    String home(Model model) {
        model.addAttribute("banners", banners.visible());
        return "home";
    }

    @GetMapping({"/products", "/products/{id:[0-9]+}", "/shops/{slug}"})
    String products() {
        return "catalog";
    }

    @GetMapping({"/login", "/register", "/forgot-password", "/reset-password", "/verify"})
    String auth() {
        return "auth";
    }

    @GetMapping({"/account", "/account/addresses", "/account/orders", "/account/orders/{id:[0-9]+}",
            "/account/notifications"})
    String account() {
        return "account";
    }

    @GetMapping("/account/wishlist")
    String favorites() {
        return "favorites";
    }

    @GetMapping("/account/messages")
    String messages() {
        return "messages";
    }

    @GetMapping({"/admin", "/admin/orders", "/admin/orders/{id:[0-9]+}", "/admin/users",
            "/admin/promotions", "/admin/chat", "/admin/reviews", "/admin/reports", "/admin/banners", "/admin/commissions", "/admin/audit-logs"})
    String admin() {
        return "admin/dashboard";
    }

    @GetMapping("/cart")
    String cart() {
        return "cart";
    }

    @GetMapping("/checkout")
    String checkout() {
        return "checkout";
    }

    @GetMapping("/payment")
    public String payment() {
        return "payment";
    }

    @GetMapping("/order-success")
    String orderSuccess() {
        return "order-success";
    }

    @GetMapping("/about")
    String about() {
        return "about";
    }

    @GetMapping("/contact")
    String contact(@Value("${SUPPORT_EMAIL:}") String address, Model model) {
        model.addAttribute("supportEmail", address.strip());
        return "contact";
    }

    @GetMapping("/promotions")
    String promotions() {
        return "promotions";
    }

    @GetMapping("/seller/register")
    String registration() {
        return "seller-register";
    }

    @GetMapping({"/manager", "/manager/shops", "/manager/products", "/manager/reviews",
            "/manager/audit-logs", "/manager/orders", "/manager/shipments", "/manager/cancellations"})
    String manager() {
        return "admin/manager";
    }

    @GetMapping("/manage")
    String manage() {
        return "admin/manage";
    }
}
