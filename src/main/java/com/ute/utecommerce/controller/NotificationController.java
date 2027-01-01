package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.CustomerAccount.Notices;
import com.ute.utecommerce.service.CustomerAccountService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/api/notifications", "/api/customer/notifications"})
@PreAuthorize("hasAnyRole('CUSTOMER','SELLER','MANAGER','ADMIN')")
public class NotificationController {
    private final CustomerAccountService account;

    @GetMapping
    public Notices notifications(@AuthenticationPrincipal Long actor,
                                 @RequestParam(defaultValue="false") boolean unread,
                                 @RequestParam(required=false) Boolean read,
                                 @RequestParam(required=false) @Pattern(regexp="[A-Z0-9_]{1,50}") String type,
                                 @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return account.notices(actor, unread ? Boolean.FALSE : read, type, page);
    }

    public record Count(long unread) {}

    @GetMapping("/unread-count")
    public Count unread(@AuthenticationPrincipal Long actor) {
        return new Count(account.unread(actor));
    }

    @PutMapping("/{id}/read")
    @ResponseStatus(NO_CONTENT)
    public void read(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        account.read(actor,id);
    }

    @PutMapping("/read-all")
    @ResponseStatus(NO_CONTENT)
    public void readAll(@AuthenticationPrincipal Long actor) {
        account.read(actor,null);
    }
}
