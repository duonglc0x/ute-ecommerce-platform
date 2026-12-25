package com.ute.utecommerce.controller;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.dto.CustomerAccount.*;
import com.ute.utecommerce.service.CustomerAccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/customer")
public class CustomerAccountController {
    private final CustomerAccountService account;

    @GetMapping("/addresses")
    List<AddressView> addresses(@AuthenticationPrincipal Long actor) {
        return account.addresses(actor);
    }

    @PostMapping("/addresses")
    AddressView create(@AuthenticationPrincipal Long actor, @Valid @RequestBody AddressInput input) {
        return account.saveAddress(actor,null,input);
    }

    @PutMapping("/addresses/{id}")
    AddressView edit(@AuthenticationPrincipal Long actor, @PathVariable Long id,
                     @Valid @RequestBody AddressInput input) {
        return account.saveAddress(actor,id,input);
    }

    @DeleteMapping("/addresses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        account.deleteAddress(actor,id);
    }

    @GetMapping("/notifications")
    Notices notifications(@AuthenticationPrincipal Long actor, @RequestParam(defaultValue="false") boolean unread,
                          @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return account.notices(actor,unread,page);
    }

    @PutMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        account.read(actor,id);
    }

    @PutMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal Long actor) {
        account.read(actor,null);
    }

    @GetMapping("/orders")
    History orders(@AuthenticationPrincipal Long actor, @RequestParam(required=false) ShopOrderStatus status,
                   @RequestParam(defaultValue="") @Size(max=255) String q,
                   @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return account.history(actor,status,q,page);
    }

    @GetMapping("/orders/{id}")
    Purchase detail(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return account.detail(actor,id);
    }
}
