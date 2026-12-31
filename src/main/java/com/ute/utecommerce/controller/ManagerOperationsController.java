package com.ute.utecommerce.controller;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.ManagerOperations.*;
import com.ute.utecommerce.dto.Products.*;
import com.ute.utecommerce.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager")
@RequiredArgsConstructor
public class ManagerOperationsController {
    private final ManagerQueryService queries;
    private final ProductService products;
    private final ReviewService reviews;

    @GetMapping("/dashboard")
    Dashboard dashboard() {
        return queries.dashboard();
    }

    @GetMapping("/shops")
    Results<ShopRow> shops(@RequestParam(defaultValue="") @Size(max=255) String q,
                           @RequestParam(required=false) ShopStatus status,
                           @RequestParam(required=false) LocalDate from,
                           @RequestParam(required=false) LocalDate to,
                           @RequestParam(defaultValue="newest") @Pattern(regexp="newest|oldest|name") String sort,
                           @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.shops(q.strip(), status, from, to, sort, page);
    }

    @GetMapping("/shops/{id}")
    ShopDetail shop(@PathVariable @Positive Long id) {
        return queries.shop(id);
    }

    @GetMapping("/products")
    Results<ProductRow> products(@RequestParam(defaultValue="") @Size(max=255) String q,
                                 @RequestParam(required=false) @Positive Long shopId,
                                 @RequestParam(required=false) @Positive Long categoryId,
                                 @RequestParam(required=false) ProductFilter status,
                                 @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.products(q.strip(), shopId, categoryId, status, page);
    }

    @GetMapping("/products/{id}")
    Detail product(@PathVariable @Positive Long id) {
        return queries.product(id);
    }

    @PostMapping("/products/{id}/{action:approve|reject}")
    Detail decide(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @PathVariable String action,
                  @Valid @RequestBody Moderation input) {
        var decision = action.equals("approve") ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED;
        return products.review(actor, id, new Decision(decision, input.reason(), input.updatedAt()));
    }

    @PostMapping("/products/{id}/{action:hide|restore}")
    Detail visibility(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @PathVariable String action,
                      @Valid @RequestBody Moderation input) {
        return products.setVisibility(actor, id, input.updatedAt(), action.equals("restore"), input.reason());
    }

    @GetMapping("/reviews")
    Results<Feedback> reviews(@RequestParam(defaultValue="") @Size(max=255) String q,
                              @RequestParam(required=false) @Positive Long shopId,
                              @RequestParam(defaultValue="0") @Min(0) @Max(5) byte rating,
                              @RequestParam(defaultValue="") @Pattern(regexp="|VISIBLE|HIDDEN") String status,
                              @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.reviews(q.strip(), shopId, rating, status, page);
    }

    @GetMapping("/reviews/{id}")
    Feedback review(@PathVariable @Positive Long id) {
        return queries.review(id);
    }

    @PatchMapping("/reviews/{id}/visibility")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void visibility(@PathVariable @Positive Long id, @Valid @RequestBody Visibility input) {
        reviews.setVisibility(id, input.visible(), input.reason());
    }

    @GetMapping("/orders")
    Results<Parcel> orders(@RequestParam(defaultValue="") @Size(max=255) String q,
                           @RequestParam(required=false) ShopOrderStatus status,
                           @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.orders(q.strip(), status, page);
    }
}
