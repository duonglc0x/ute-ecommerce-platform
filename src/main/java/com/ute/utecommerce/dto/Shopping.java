package com.ute.utecommerce.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class Shopping {
    private Shopping() {}

    // Jackson otherwise truncates a fractional id before Bean Validation sees it.
    public static final class IdReader extends ValueDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Long.class, "Mã phải là số nguyên.");
            }
            return parser.getLongValue();
        }
    }

    public record AddCartItemRequest(@NotNull @Positive @JsonDeserialize(using=IdReader.class) Long variantId,
            @NotNull @Positive @Digits(integer=10, fraction=0) @Max(Integer.MAX_VALUE) BigDecimal quantity) {}
    public record UpdateCartItemRequest(
            @NotNull @Positive @Digits(integer=10, fraction=0) @Max(Integer.MAX_VALUE) BigDecimal quantity) {}
    public record MergeCartRequest(@NotEmpty @Size(max=500) List<@NotNull @Valid AddCartItemRequest> items) {}
    public record MergeWishlistRequest(@NotEmpty @Size(max=500) @JsonDeserialize(contentUsing=IdReader.class)
            List<@NotNull @Positive Long> productIds) {}

    public record CartResponse(Long cartId, long totalQuantity, BigDecimal subtotal,
                               List<CartShopResponse> shops, List<Rejected> rejected) {}
    public record CartShopResponse(Long shopId, String shopName, List<CartItemResponse> items) {}
    public record CartItemResponse(Long cartItemId, Long productId, Long variantId, String productName,
            String sku, String variantName, List<String> attributes, String imageUrl, BigDecimal price,
            BigDecimal originalPrice, int quantity, int availableStock, BigDecimal lineTotal,
            boolean available, String unavailableReason) {}

    public record WishlistResponse(List<WishlistItemResponse> items, List<Rejected> rejected) {}
    public record WishlistItemResponse(Long productId, String productName, String imageUrl, String brandName,
            String shopName, BigDecimal price, BigDecimal originalPrice, int variantCount, Long variantId,
            long availableQuantity, boolean published) {}
    public record Rejected(Long id, String reason) {}
}
