package com.ute.utecommerce.controller;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import com.ute.utecommerce.dto.Products.*;
import com.ute.utecommerce.service.ProductService;
import com.ute.utecommerce.service.ProductQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService products;
    private final ProductQueryService queries;

    @GetMapping("/shops/{slug}")
    Storefront storefront(@PathVariable @Size(max=255) String slug) {
        return queries.storefront(slug);
    }

    @GetMapping({"/catalog/products", "/shops/{slug}/products"})
    Results<Item> catalog(@PathVariable(required=false) @Size(max=255) String slug,
                          @RequestParam(defaultValue="") @Size(max=255) String q,
                          @RequestParam(required=false) @Positive Long categoryId,
                          @RequestParam(required=false) @Positive Long brandId,
                          @RequestParam(required=false) @PositiveOrZero BigDecimal minPrice,
                          @RequestParam(required=false) @PositiveOrZero BigDecimal maxPrice,
                          @RequestParam(defaultValue="false") boolean inStock,
                          @RequestParam(defaultValue="false") boolean discounted,
                          @RequestParam(defaultValue="newest") @Pattern(regexp="newest|priceAsc|priceDesc") String sort,
                          @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.catalog(slug, q, categoryId, brandId, minPrice, maxPrice, inStock, discounted, sort, page);
    }

    @GetMapping("/catalog/products/{id}")
    Detail detail(@PathVariable Long id) {
        return queries.visible(id);
    }

    @GetMapping("/seller/products")
    Results<Item> seller(@AuthenticationPrincipal Long actor, @RequestParam(defaultValue="") @Size(max=255) String q,
                         @RequestParam(required=false) ProductStatus status,
                         @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.seller(actor, q, status, page);
    }

    @GetMapping("/seller/products/{id}")
    Detail edit(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return queries.owned(actor, id);
    }

    @PostMapping("/seller/products")
    Detail create(@AuthenticationPrincipal Long actor, @Valid @RequestBody Edit body) {
        return products.save(actor, null, body);
    }

    @PutMapping("/seller/products/{id}")
    Detail update(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Edit body) {
        return products.save(actor, id, body);
    }

    @DeleteMapping("/seller/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        products.delete(actor, id);
    }

    @GetMapping("/admin/products")
    Results<Item> admin(@RequestParam(defaultValue="") @Size(max=255) String q,
                        @RequestParam(required=false) ApprovalStatus approvalStatus,
                        @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page) {
        return queries.reviewList(q, approvalStatus, page);
    }

    @GetMapping("/admin/products/{id}")
    Detail reviewDetail(@PathVariable Long id) {
        return queries.forReview(id);
    }

    @PutMapping("/admin/products/{id}/approval")
    Detail review(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Decision body) {
        return products.review(actor, id, body);
    }
}
