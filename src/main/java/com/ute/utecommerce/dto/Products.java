package com.ute.utecommerce.dto;

import com.ute.utecommerce.constant.ApprovalStatus;
import com.ute.utecommerce.constant.ProductStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class Products {
    private Products() {}

    public record Edit(@NotBlank @Size(max=255) String name,
                       @NotBlank @Size(max=255) @Pattern(regexp="[a-z0-9]++(?:-[a-z0-9]++)*+") String slug,
                       @NotNull @Positive Long categoryId, @Positive Long brandId,
                       @Size(max=1000) String shortDescription, @Size(max=100000) String description,
                       @NotNull ProductStatus status, LocalDateTime updatedAt,
                       @Size(max=12) List<@Valid @NotNull Photo> images,
                       @Size(max=100) List<@Valid @NotNull Spec> specifications,
                       @NotEmpty @Size(max=100) List<@Valid @NotNull Sku> variants) {}

    public record Photo(@NotBlank @Size(max=500) String imageUrl) {}
    public record Spec(@NotBlank @Size(max=255) String name, @NotBlank @Size(max=10000) String value) {}
    public record Sku(@Positive Long id, @NotBlank @Size(max=100) String sku, @Size(max=255) String name,
                      @NotNull @PositiveOrZero @Digits(integer=13, fraction=2) BigDecimal price,
                      @PositiveOrZero @Digits(integer=13, fraction=2) BigDecimal originalPrice,
                      @PositiveOrZero @Digits(integer=10, fraction=0) @Max(Integer.MAX_VALUE) BigDecimal initialStock,
                      @PositiveOrZero Integer weightGram,
                      @Size(max=500) String imageUrl, @Pattern(regexp="ACTIVE|INACTIVE") String status,
                      @Size(max=30) List<@NotNull @Positive Long> attributeValueIds) {}

    public record Decision(@NotNull ApprovalStatus approvalStatus, @Size(max=2000) String reason,
                           @NotNull LocalDateTime updatedAt) {}

    public record Results<T>(List<T> items, int totalPages, long totalElements) {}

    public record Item(Long id, String name, Long categoryId, Long brandId, String shopName, String shopSlug, String imageUrl,
                       BigDecimal price, BigDecimal originalPrice, long availableQuantity,
                       ProductStatus status, ApprovalStatus approvalStatus, int variantCount, Long variantId) {}

    public record Storefront(Long id, String name, String slug, String description, String logoUrl, String bannerUrl,
                             LocalDateTime createdAt, long productCount, long reviewCount, Double averageRating) {}

    public record Detail(Long id, String name, String slug, Long shopId, String shopName, String shopSlug, Long categoryId, Long brandId,
                         String shortDescription, String description, ProductStatus status,
                         ApprovalStatus approvalStatus, String rejectionReason, LocalDateTime updatedAt,
                         List<Photo> images, List<Spec> specifications, List<Variant> variants) {}

    public record Variant(Long id, String sku, String name, BigDecimal price, BigDecimal originalPrice,
                          int availableQuantity, Integer weightGram, String imageUrl,
                          String status, List<Long> attributeValueIds) {}
}
