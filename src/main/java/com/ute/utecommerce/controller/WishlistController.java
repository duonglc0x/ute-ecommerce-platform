package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Shopping.*;
import com.ute.utecommerce.service.WishlistService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/customer/wishlist")
public class WishlistController {
    private final WishlistService wishlist;

    @GetMapping
    WishlistResponse get(@AuthenticationPrincipal Long actor) {
        return wishlist.get(actor);
    }

    @GetMapping("/ids")
    List<Long> ids(@AuthenticationPrincipal Long actor) {
        return wishlist.ids(actor);
    }

    @PutMapping("/{productId}")
    WishlistResponse add(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long productId) {
        return wishlist.add(actor, productId);
    }

    @DeleteMapping("/{productId}")
    WishlistResponse remove(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long productId) {
        return wishlist.remove(actor, productId);
    }

    @PostMapping("/merge")
    WishlistResponse merge(@AuthenticationPrincipal Long actor, @Valid @RequestBody MergeWishlistRequest input) {
        return wishlist.merge(actor, input.productIds());
    }
}
