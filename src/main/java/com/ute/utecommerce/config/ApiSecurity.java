package com.ute.utecommerce.config;

import com.ute.utecommerce.service.TokenService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableMethodSecurity
public class ApiSecurity {
    @Bean
    BCryptPasswordEncoder passwords() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, TokenService tokens) throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.ignoringRequestMatchers("/api/**"))
                .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> res.setStatus(401))
                        .accessDeniedHandler((req,res,ex) -> res.setStatus(403)))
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
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                            throws ServletException, IOException {
                        String header = req.getHeader("Authorization");
                        if (header != null && header.startsWith("Bearer ")) {
                            var auth = tokens.authenticate(header.substring(7));
                            if (auth != null) SecurityContextHolder.getContext().setAuthentication(auth);
                        }
                        chain.doFilter(req, res);
                    }
                }, UsernamePasswordAuthenticationFilter.class).build();
    }
}
