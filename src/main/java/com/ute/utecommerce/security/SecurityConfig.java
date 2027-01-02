package com.ute.utecommerce.security;

import com.ute.utecommerce.filter.JwtAuthenticationFilter;
import com.ute.utecommerce.service.TokenService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder passwords() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, TokenService tokens, JwtTokenProvider jwt, ObjectMapper json)
            throws Exception {
        // Owned by the security chain only. A Filter bean would also be registered by the servlet container.
        var jwtAuthenticationFilter = new JwtAuthenticationFilter(jwt, tokens);
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.ignoringRequestMatchers("/api/**"))
                .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) ->
                        error(req, res, json, 401, "Vui lòng đăng nhập hoặc làm mới phiên đăng nhập."))
                        .accessDeniedHandler((req, res, ex) ->
                                error(req, res, json, 403, "Bạn không có quyền thực hiện thao tác này.")))
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/css/**", "/js/**", "/images/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/products", "/products/*", "/manage",
                                "/seller/register", "/shops/*", "/api/shops/*", "/api/shops/*/products",
                                "/manager", "/manager/shops", "/manager/products", "/manager/reviews",
                                "/manager/audit-logs", "/manager/orders", "/manager/shipments", "/manager/cancellations",
                                "/login", "/register", "/forgot-password", "/reset-password", "/verify",
                                "/cart", "/checkout", "/payment", "/order-success", "/about", "/contact", "/promotions",
                                "/account", "/account/addresses", "/account/orders", "/account/orders/*",
                                "/account/wishlist", "/account/notifications", "/admin", "/admin/orders",
                                "/admin/orders/*", "/admin/users", "/admin/promotions", "/admin/chat",
                                "/admin/reviews", "/admin/reports", "/admin/banners", "/admin/commissions", "/admin/audit-logs", "/ws", "/account/messages",
                                "/webjars/stomp__stompjs/7.1.0/bundles/stomp.umd.min.js",
                                "/api/products/*/reviews", "/api/products/*/reviews/summary",
                                "/api/catalog/options", "/api/catalog/products", "/api/catalog/products/*").permitAll()
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/api/auth/verify",
                                "/api/auth/resend", "/api/auth/forgot-password", "/api/auth/reset-password",
                                "/api/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/payment/casso/webhook").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/manager/**").hasAnyRole("MANAGER", "ADMIN")
                        .requestMatchers("/api/seller/**").hasRole("SELLER")
                        .requestMatchers("/api/customer/**").hasRole("CUSTOMER")
                        .requestMatchers("/api/chat/**").hasAnyRole("CUSTOMER", "SELLER")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void error(HttpServletRequest request, HttpServletResponse response,
                              ObjectMapper json, int status, String message) throws IOException {
        if (!request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            response.sendError(status);
            return;
        }
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), Map.of("message", message));
    }
}
