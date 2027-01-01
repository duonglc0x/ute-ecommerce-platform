package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Payments;
import com.ute.utecommerce.repository.CassoEventRepository;
import com.ute.utecommerce.service.CodService;
import com.ute.utecommerce.service.PaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService payments;
    private final CodService cod;
    private final CassoEventRepository events;

    @GetMapping("/api/customer/orders/{orderId}/payment")
    Payments.View history(@AuthenticationPrincipal Long actor, @PathVariable Long orderId) {
        return payments.view(actor,orderId,null,false);
    }

    @GetMapping("/api/customer/payments/{code}/status")
    Payments.View status(@AuthenticationPrincipal Long actor, @PathVariable String code) {
        return payments.view(actor,null,code,false);
    }

    @GetMapping("/api/customer/payments/{code}/qr")
    Payments.View qr(@AuthenticationPrincipal Long actor, @PathVariable String code) {
        return payments.view(actor,null,code,true);
    }

    @PostMapping({"/api/admin/orders/{orderId}/parcels/{parcelId}/cod",
            "/api/manager/orders/{orderId}/parcels/{parcelId}/cod"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void collect(@PathVariable @Positive Long orderId, @PathVariable @Positive Long parcelId,
                 @Valid @RequestBody Payments.Collection input) {
        cod.collect(orderId,parcelId,input.amount());
    }

    @GetMapping("/api/admin/payments")
    Payments.Page list(@RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return payments.list(page);
    }

    @GetMapping("/api/admin/payments/casso-events")
    Payments.Events reconciliation(@RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        var rows = events.findAll(PageRequest.of(page,20,Sort.by("id").descending()));
        return new Payments.Events(rows.stream().map(e -> new Payments.Event(e.getProviderTransactionId(),
                e.getPaymentCode(), e.getBankReference(), e.getAccountSuffix(), e.getAmount(),
                e.getOutcome(), e.getReceivedAt())).toList(),page,rows.getTotalPages());
    }
}
