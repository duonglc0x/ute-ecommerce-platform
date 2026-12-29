package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.DiscountType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class Vouchers {
    private Vouchers() {}

    public record Edit(
            @NotBlank @Size(max=50) String code,
            @NotBlank @Size(max=255) String name,
            @NotNull DiscountType discountType,
            @NotNull @Positive @Digits(integer=13, fraction=2) BigDecimal discountValue,
            @Positive @Digits(integer=13, fraction=2) BigDecimal maxDiscount,
            @PositiveOrZero @Digits(integer=13, fraction=2) BigDecimal minOrderValue,
            @Positive Integer usageLimit,
            @Positive Integer perUserLimit,
            @NotNull LocalDateTime startAt,
            @NotNull LocalDateTime endAt,
            @Pattern(regexp="ACTIVE|INACTIVE") String status,
            @Size(max=500) List<@NotNull @Positive Long> productIds) {}

    public record Status(@NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status) {}

    public record View(Long id, String code, String name, Long shopId, String voucherType,
                       DiscountType discountType, BigDecimal discountValue, BigDecimal maxDiscount,
                       BigDecimal minOrderValue, Integer usageLimit, int perUserLimit,
                       LocalDateTime startAt, LocalDateTime endAt, String status,
                       List<Long> productIds, long usedCount) {}

    public record Usage(Long id, String orderCode, String shopOrderCode, BigDecimal discountAmount,
                        String status, LocalDateTime usedAt) {}

    public record Results<T>(List<T> items, int page, int totalPages) {}

    public record Applied(Long voucherId, String code, Long shopId, BigDecimal discountAmount,
                          Map<Long,BigDecimal> allocations) {}

    public record Pricing(List<Applied> applied, Map<Long,BigDecimal> lineDiscounts) {}
}
