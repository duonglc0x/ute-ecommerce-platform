package com.ute.utecommerce.dto;

import com.ute.utecommerce.dto.CustomerAccount.AddressView;
import com.ute.utecommerce.dto.Shopping.IdReader;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class Checkout {
    private Checkout() {}

    public record Request(
            @NotEmpty @Size(max=500) @JsonDeserialize(contentUsing=IdReader.class)
            List<@NotNull @Positive Long> cartItemIds,
            @Positive @JsonDeserialize(using=IdReader.class) Long addressId,
            @Size(max=30) String paymentMethod,
            @Size(max=500) List<@NotNull @Valid Choice> shops,
            @Pattern(regexp="[0-9a-f]{64}") String quote) {}

    public record Choice(@NotNull @Positive @JsonDeserialize(using=IdReader.class) Long shopId,
                         @Size(max=30) String shippingMethod, @Size(max=500) String note) {}

    public record Item(Long cartItemId, Long productId, Long variantId, String productName,
                       String variantName, String sku, String imageUrl, int quantity,
                       BigDecimal unitPrice, BigDecimal lineTotal, int availableStock) {}

    public record Group(Long shopId, String shopName, List<Item> items, String shippingMethod, String note,
                        BigDecimal subtotal, BigDecimal shippingFee, BigDecimal discountAmount, BigDecimal totalAmount) {}

    public record Preview(AddressView address, List<AddressView> addresses, List<Group> shops,
                          BigDecimal subtotal, BigDecimal shippingFee, BigDecimal discountAmount, BigDecimal totalAmount,
                          List<String> paymentMethods, boolean canPlaceOrder, String quote) {}

    public record Result(Long orderId, String orderCode, BigDecimal totalAmount, boolean replayed) {}
}
