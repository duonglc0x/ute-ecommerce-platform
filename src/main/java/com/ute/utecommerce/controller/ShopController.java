package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Shops.*;
import com.ute.utecommerce.service.ShopService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static com.ute.utecommerce.service.ShopService.Operation.*;
import static org.springframework.http.MediaType.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ShopController {
    private static final String APPLY = "/customer/shop-applications";
    private static final String MINE = APPLY + "/me";
    private static final String SELLER = "/seller/shop";
    private static final String MANAGER = "/manager/shops/{id}";
    private final ShopService shops;

    @GetMapping(MINE)
    ResponseEntity<Profile> application(@AuthenticationPrincipal Long actor) {
        return shops.application(actor).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping(value=APPLY, consumes=MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Profile register(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Edit input) {
        return shops.register(actor, input);
    }

    @PostMapping(value=APPLY, consumes=APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Profile registerJson(@AuthenticationPrincipal Long actor, @Valid @RequestBody Edit input) {
        return shops.register(actor, input);
    }

    @PutMapping(value=MINE, consumes=MULTIPART_FORM_DATA_VALUE)
    Profile edit(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Edit input) {
        return shops.editRejected(actor, input, false);
    }

    @PutMapping(value=MINE, consumes=APPLICATION_JSON_VALUE)
    Profile editJson(@AuthenticationPrincipal Long actor, @Valid @RequestBody Edit input) {
        return shops.editRejected(actor, input, false);
    }

    @PostMapping(value=MINE + "/resubmit", consumes=MULTIPART_FORM_DATA_VALUE)
    Profile resubmit(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Edit input) {
        return shops.editRejected(actor, input, true);
    }

    @PostMapping(value=MINE + "/resubmit", consumes=APPLICATION_JSON_VALUE)
    Profile resubmitJson(@AuthenticationPrincipal Long actor, @Valid @RequestBody Edit input) {
        return shops.editRejected(actor, input, true);
    }

    @GetMapping(SELLER)
    Profile profile(@AuthenticationPrincipal Long actor) {
        return shops.sellerProfile(actor);
    }

    @PutMapping(value=SELLER, consumes=MULTIPART_FORM_DATA_VALUE)
    Profile update(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Edit input) {
        return shops.update(actor, input);
    }

    @PutMapping(value=SELLER, consumes=APPLICATION_JSON_VALUE)
    Profile updateJson(@AuthenticationPrincipal Long actor, @Valid @RequestBody Edit input) {
        return shops.update(actor, input);
    }

    @PostMapping(MANAGER + "/approve")
    Outcome approve(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return shops.decide(actor, id, APPROVE, null);
    }

    @PostMapping(MANAGER + "/reject")
    Outcome reject(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Decision input) {
        return shops.decide(actor, id, REJECT, input);
    }

    @PostMapping(MANAGER + "/suspend")
    Outcome suspend(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Decision input) {
        return shops.decide(actor, id, SUSPEND, input);
    }

    @PostMapping(MANAGER + "/reactivate")
    Outcome reactivate(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return shops.decide(actor, id, REACTIVATE, null);
    }
}
