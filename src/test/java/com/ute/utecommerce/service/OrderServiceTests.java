package com.ute.utecommerce.service;

import com.ute.utecommerce.entity.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class OrderServiceTests {
    @Test
    void usesFirstMatchingCommissionAndFallsBackToZero() {
        var shop = new Shop();
        shop.setId(1L);
        var category = new Category();
        category.setId(2L);
        var exact = new CommissionConfig();
        exact.setShop(shop);
        exact.setCategory(category);
        exact.setRate(BigDecimal.TEN);
        var standard = new CommissionConfig();
        standard.setRate(BigDecimal.ONE);
        var rates = List.of(exact,standard);
        assertThat(OrderService.rateFor(rates,1L,2L)).isEqualByComparingTo("10");
        assertThat(OrderService.rateFor(rates,1L,3L)).isEqualByComparingTo("1");
        assertThat(OrderService.rateFor(List.of(exact),3L,2L)).isZero();
    }
}
