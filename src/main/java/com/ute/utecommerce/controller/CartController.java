package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Shopping.*;
import com.ute.utecommerce.service.CartService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/customer/cart")
public class CartController {
    private final CartService cart;

    @GetMapping
    CartResponse get(@AuthenticationPrincipal Long actor) {
        return cart.get(actor);
    }

    @PostMapping("/items")
    CartResponse add(@AuthenticationPrincipal Long actor, @Valid @RequestBody AddCartItemRequest input) {
        return cart.add(actor, input);
    }

    @PutMapping("/items/{cartItemId}")
    CartResponse update(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long cartItemId,
                        @Valid @RequestBody UpdateCartItemRequest input) {
        return cart.update(actor, cartItemId, input);
    }

    @DeleteMapping("/items/{cartItemId}")
    CartResponse remove(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long cartItemId) {
        return cart.remove(actor, cartItemId);
    }

    @DeleteMapping
    CartResponse clear(@AuthenticationPrincipal Long actor) {
        return cart.clear(actor);
    }

    @PostMapping("/merge")
    CartResponse merge(@AuthenticationPrincipal Long actor, @Valid @RequestBody MergeCartRequest input) {
        return cart.merge(actor, input);
    }
}
