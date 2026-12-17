package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Accounts.*;
import com.ute.utecommerce.service.*;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accounts;
    private final TokenService tokens;

    @PostMapping("/auth/register")
    void register(@Valid @RequestBody Register body) {
        accounts.register(body);
    }

    @PostMapping("/auth/verify")
    void verify(@Valid @RequestBody Code body) {
        accounts.verify(body);
    }

    @PostMapping("/auth/resend")
    void resend(@Valid @RequestBody EmailRequest body) {
        accounts.requestCode(body.email(), false);
    }

    @PostMapping("/auth/forgot-password")
    void forgot(@Valid @RequestBody EmailRequest body) {
        accounts.requestCode(body.email(), true);
    }

    @PostMapping("/auth/reset-password")
    void reset(@Valid @RequestBody Reset body) {
        accounts.reset(body);
    }

    @PostMapping("/auth/login")
    Tokens login(@Valid @RequestBody Login body) {
        return accounts.login(body);
    }

    @PostMapping("/auth/refresh")
    Tokens refresh(@Valid @RequestBody Refresh body) {
        return tokens.rotate(body.refreshToken());
    }

    @PostMapping("/auth/logout")
    void logout(@AuthenticationPrincipal Long id) {
        accounts.logout(id);
    }

    @GetMapping("/account")
    Account me(@AuthenticationPrincipal Long id) {
        return accounts.profile(id);
    }

    @PutMapping("/account")
    Account update(@AuthenticationPrincipal Long id, @Valid @RequestBody Profile body) {
        return accounts.update(id, body);
    }

    @PutMapping("/account/password")
    void change(@AuthenticationPrincipal Long id, @Valid @RequestBody Change body) {
        accounts.change(id, body);
    }

    @GetMapping("/admin/users")
    List<Account> list(@RequestParam(defaultValue="0") int page, @RequestParam(required=false) String email) {
        return accounts.list(page, email);
    }

    @PutMapping("/admin/users/{id}/roles")
    Account roles(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Permissions body) {
        return accounts.administer(actor, id, body.roles(), null);
    }

    @PutMapping("/admin/users/{id}/status")
    Account status(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Status body) {
        return accounts.administer(actor, id, null, body.status());
    }
}
