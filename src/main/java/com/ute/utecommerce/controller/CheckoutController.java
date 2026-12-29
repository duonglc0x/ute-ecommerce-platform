package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Checkout.*;
import com.ute.utecommerce.service.CheckoutService;
import com.ute.utecommerce.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/customer")
public class CheckoutController {
    private final CheckoutService checkout;
    private final OrderService orders;

    @PostMapping("/checkout/preview")
    Preview preview(@AuthenticationPrincipal Long actor, @Valid @RequestBody Request request) {
        return checkout.preview(actor, request);
    }

    @PostMapping("/orders")
    ResponseEntity<Result> create(@AuthenticationPrincipal Long actor, @Valid @RequestBody Request request,
            @RequestHeader("Idempotency-Key")
            @Pattern(regexp="(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") String key) {
        var result = orders.createOrder(actor, request, key.toLowerCase(java.util.Locale.ROOT));
        return ResponseEntity.status(result.replayed() ? 200 : 201).body(result);
    }
}
