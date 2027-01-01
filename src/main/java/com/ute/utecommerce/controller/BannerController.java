package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Banners.*;
import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.service.BannerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/banners")
@RequiredArgsConstructor
public class BannerController {
    private final BannerService banners;

    @GetMapping
    Results<View> list(@RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return banners.list(page);
    }

    @PostMapping(consumes="multipart/form-data")
    View create(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Input form) {
        return banners.save(actor, null, form);
    }

    @PutMapping(value="/{id}", consumes="multipart/form-data")
    View update(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @ModelAttribute Input form) {
        return banners.save(actor, id, form);
    }

    @PatchMapping("/{id}/status")
    View status(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @RequestBody Toggle toggle) {
        return banners.toggle(actor, id, toggle.active());
    }
}
