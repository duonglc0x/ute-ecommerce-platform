package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class Inventory {
    private Inventory() {}

    // Validate before conversion so a fractional quantity cannot be truncated during JSON binding.
    public record Adjustment(
            @NotNull @Digits(integer=10, fraction=0) @Min(Integer.MIN_VALUE) @Max(Integer.MAX_VALUE) BigDecimal delta,
            @Size(max=1000) String note,
            @NotNull @PositiveOrZero Long version) {}

    public record Item(Long id, Long productId, String productName, String sku, String name, String imageUrl,
                       int stockQuantity, int reservedQuantity, int availableQuantity, String status, Long version) {}

    public record Movement(Long id, String transactionType, int quantityDelta, int stockBefore, int stockAfter,
                           String note, LocalDateTime createdAt) {}

    public record Results<T>(List<T> items, int totalPages, long totalElements) {}
}
