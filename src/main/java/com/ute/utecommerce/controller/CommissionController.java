package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Commissions.*;
import com.ute.utecommerce.dto.Products.Results;
import com.ute.utecommerce.service.CommissionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/commissions")
@RequiredArgsConstructor
public class CommissionController {
    private final CommissionService commissions;

    @GetMapping
    Results<View> list(@RequestParam(required=false) State state,
                       @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return commissions.list(state, page);
    }

    @GetMapping("/{id}")
    View get(@PathVariable @Positive Long id) {
        return commissions.get(id);
    }

    @PostMapping
    View create(@AuthenticationPrincipal Long actor, @Valid @RequestBody Input body) {
        return commissions.save(actor, null, body);
    }

    @PutMapping("/{id}")
    View replace(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id,
                 @Valid @RequestBody Input body) {
        return commissions.save(actor, id, body);
    }

    @PostMapping("/{id}/expire")
    View expire(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        return commissions.expire(actor, id);
    }
}
