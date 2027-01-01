package com.ute.utecommerce.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class Commissions {
    private Commissions() {}

    public enum State { ACTIVE, UPCOMING, EXPIRED }

    // Wall times in the API are Vietnamese local time. Omit effectiveFrom for immediate start.
    public record Input(@Positive Long shopId, @Positive Long categoryId,
                        @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer=3, fraction=2) BigDecimal rate,
                        LocalDateTime effectiveFrom, LocalDateTime effectiveTo) {}

    public record View(Long id, Long shopId, String shopName, Long categoryId, String categoryName,
                       BigDecimal rate, LocalDateTime effectiveFrom, LocalDateTime effectiveTo, State state) {}
}
