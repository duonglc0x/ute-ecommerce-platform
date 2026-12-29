package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Checkout;
import com.ute.utecommerce.dto.Vouchers.View;
import com.ute.utecommerce.service.CheckoutService;
import com.ute.utecommerce.service.VoucherManagementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customer/vouchers")
@RequiredArgsConstructor
public class VoucherController {
    private final CheckoutService checkout;
    private final VoucherManagementService vouchers;

    @GetMapping("/available")
    List<View> available(@AuthenticationPrincipal Long actor, @RequestParam(required=false) @Positive Long shopId) {
        return vouchers.available(actor, shopId);
    }

    @PostMapping("/validate")
    Checkout.Preview validate(@AuthenticationPrincipal Long actor, @Valid @RequestBody Checkout.Request body) {
        return checkout.preview(actor, body);
    }
}
