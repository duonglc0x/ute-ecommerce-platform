package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Inventory.*;
import com.ute.utecommerce.service.InventoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/seller/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService inventory;

    @GetMapping
    Results<Item> list(@AuthenticationPrincipal Long actor,
                       @RequestParam(defaultValue = "") @Size(max=255) String q,
                       @RequestParam(defaultValue = "0") int page) {
        return inventory.list(actor, q, page);
    }

    @PostMapping("/{id}/adjust")
    Item adjust(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Adjustment body) {
        return inventory.adjust(actor, id, body);
    }

    @GetMapping("/{id}/history")
    Results<Movement> history(@AuthenticationPrincipal Long actor, @PathVariable Long id,
                              @RequestParam(defaultValue = "0") int page) {
        return inventory.history(actor, id, page);
    }
}
