package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Reviews.*;
import com.ute.utecommerce.service.ReviewService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ReviewController {
    private final ReviewService reviews;

    @GetMapping("/products/{productId}/reviews")
    Results visible(@PathVariable Long productId,
                    @RequestParam(defaultValue="0") @Min(0) @Max(5) byte rating,
                    @RequestParam(defaultValue="false") boolean hasImages,
                    @RequestParam(defaultValue="false") boolean hasComment,
                    @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return reviews.visible(productId, rating, hasImages, hasComment, page);
    }

    @GetMapping("/products/{productId}/reviews/summary")
    Summary productSummary(@PathVariable Long productId) {
        return reviews.productSummary(productId);
    }

    @GetMapping("/customer/order-items/{orderItemId}/review-eligibility")
    Eligibility eligibility(@AuthenticationPrincipal Long actor, @PathVariable Long orderItemId) {
        return reviews.eligibility(actor, orderItemId);
    }

    @PostMapping(value="/customer/reviews", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    View create(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Submission input) {
        return reviews.create(actor, input);
    }

    @GetMapping("/customer/reviews")
    Results mine(@AuthenticationPrincipal Long actor,
                 @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return reviews.mine(actor, page);
    }

    @GetMapping("/customer/reviews/{id}")
    View detail(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return reviews.mine(actor, id);
    }

    @GetMapping("/seller/reviews")
    Results shop(@AuthenticationPrincipal Long actor,
                 @RequestParam(defaultValue="0") @Min(0) @Max(5) byte rating,
                 @RequestParam(defaultValue="") @Size(max=255) String q,
                 @RequestParam(required=false) Boolean replied,
                 @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return reviews.shop(actor, rating, q, replied, page);
    }

    @GetMapping("/seller/reviews/summary")
    Summary shopSummary(@AuthenticationPrincipal Long actor) {
        return reviews.shopSummary(actor);
    }

    @PutMapping("/seller/reviews/{id}/reply")
    View reply(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Reply input) {
        return reviews.reply(actor, id, input);
    }
}
