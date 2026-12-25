package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.AdminConsole.*;
import com.ute.utecommerce.service.AdminConsoleService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/console")
@RequiredArgsConstructor
public class AdminConsoleController {
    private final AdminConsoleService console;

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
    Slice<Person> users(@RequestParam(defaultValue="") @Size(max=255) String q,
                        @RequestParam(defaultValue="") @Size(max=30) String role,
                        @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return console.users(q, role, page);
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
