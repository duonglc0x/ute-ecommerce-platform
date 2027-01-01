package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.AdminConsole.*;
import com.ute.utecommerce.service.AdminConsoleService;
import com.ute.utecommerce.constant.UserStatus;
import com.ute.utecommerce.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/console")
@RequiredArgsConstructor
public class AdminConsoleController {
    private final AdminConsoleService console;
    private final AccountService accounts;

    @GetMapping("/summary")
    Summary summary(@RequestParam(required=false) @Min(2000) @Max(9998) Integer year) {
        return console.summary(year);
    }

    @GetMapping("/orders")
    Slice<Purchase> orders(@RequestParam(defaultValue="") @Size(max=255) String q,
                           @RequestParam(defaultValue="") @Size(max=30) String payment,
                           @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.orders(q, payment, page);
    }

    @GetMapping("/orders/{id}")
    OrderDetail order(@PathVariable Long id) {
        return console.order(id);
    }

    @GetMapping("/promotions")
    Slice<Discount> promotions(@RequestParam(defaultValue="") @Size(max=255) String q,
                               @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.promotions(q, page);
    }

    @GetMapping("/users")
    People users(@RequestParam(defaultValue="") @Size(max=255) String q,
                 @RequestParam(defaultValue="") @Pattern(regexp="|CUSTOMER|SELLER|MANAGER|ADMIN") String role,
                 @RequestParam(required=false) UserStatus status,
                 @RequestParam(required=false) LocalDate from, @RequestParam(required=false) LocalDate to,
                 @RequestParam(defaultValue="newest") String sort,
                 @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.users(q, role, status, from, to, sort, page);
    }

    @GetMapping("/users/{id}")
    UserDetail person(@PathVariable @Positive Long id) {
        return console.person(id);
    }

    @PostMapping("/users/{id}/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ban(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @RequestBody Ban body) {
        accounts.ban(actor, id, body.reason());
    }

    @PostMapping("/users/{id}/unban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unban(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        accounts.unban(actor, id);
    }

    @PostMapping("/users/{id}/grant-manager")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void grantManager(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        accounts.manager(actor, id, true);
    }

    @PostMapping("/users/{id}/revoke-manager")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeManager(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        accounts.manager(actor, id, false);
    }

    @GetMapping("/reviews")
    Reviews reviews(@RequestParam(defaultValue="") @Size(max=255) String q,
                    @RequestParam(defaultValue="0") @Min(0) @Max(5) byte rating,
                    @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.reviews(q, rating, page);
    }

    @GetMapping("/chat")
    Slice<ConversationRow> chat(@AuthenticationPrincipal Long actor,
                                @RequestParam(defaultValue="") @Size(max=255) String q,
                                @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.chat(actor, q, page);
    }

    @GetMapping("/chat/{id}")
    Slice<ChatMessage> messages(@AuthenticationPrincipal Long actor, @PathVariable Long id,
                                @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.messages(actor, id, page);
    }
}
