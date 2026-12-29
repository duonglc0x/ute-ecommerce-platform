package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.ProductVariant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CartServiceTests {
    @Test
    void unavailableDistinguishesDelistingSoldOutAndInsufficientStock() {
        var sku = new ProductVariant();
        assertThat(CartService.unavailable(null, 1)).contains("không còn");
        assertThat(CartService.unavailable(sku, 1)).contains("Hết hàng");
        sku.setStockQuantity(5);
        sku.setReservedQuantity(3);
        assertThat(CartService.unavailable(sku, 3)).contains("2");
        assertThat(CartService.unavailable(sku, 2)).isNull();
    }
}
