package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Vouchers.*;
import com.ute.utecommerce.service.VoucherManagementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/{area:admin|seller}/vouchers")
@RequiredArgsConstructor
public class VoucherManagementController {
    private final VoucherManagementService vouchers;

    @GetMapping
    Results<View> list(@PathVariable String area, @AuthenticationPrincipal Long actor,
                       @RequestParam(defaultValue="") @Size(max=50) String q,
                       @RequestParam(defaultValue="") @Pattern(regexp="ACTIVE|INACTIVE|") String status,
                       @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return vouchers.list(area, actor, q, status, page);
    }

    @GetMapping("/{id}")
    View detail(@PathVariable String area, @AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        return vouchers.get(area, actor, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    View create(@PathVariable String area, @AuthenticationPrincipal Long actor, @Valid @RequestBody Edit body) {
        return vouchers.save(area, actor, null, body);
    }

    @PutMapping("/{id}")
    View update(@PathVariable String area, @AuthenticationPrincipal Long actor, @PathVariable @Positive Long id,
                @Valid @RequestBody Edit body) {
        return vouchers.save(area, actor, id, body);
    }

    @PatchMapping("/{id}/status")
    View status(@PathVariable String area, @AuthenticationPrincipal Long actor, @PathVariable @Positive Long id,
                @Valid @RequestBody Status body) {
        return vouchers.status(area, actor, id, body);
    }

    @GetMapping("/{id}/usages")
    Results<Usage> usages(@PathVariable String area, @AuthenticationPrincipal Long actor,
                          @PathVariable @Positive Long id,
                          @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return vouchers.history(area, actor, id, page);
    }
}
