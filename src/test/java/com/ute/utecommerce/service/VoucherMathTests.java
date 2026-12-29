package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.entity.Voucher;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static java.math.BigDecimal.*;
import static org.assertj.core.api.Assertions.assertThat;

class VoucherMathTests {
    @Test
    void percentageRespectsMaximumAndFixedNeverExceedsEligibleSubtotal() {
        var voucher = new Voucher();
        voucher.setDiscountType(DiscountType.PERCENT);
        voucher.setDiscountValue(valueOf(20));
        voucher.setMaxDiscount(valueOf(50000));
        assertThat(VoucherMath.discount(voucher, List.of(valueOf(300000)))).isEqualByComparingTo("50000");
        voucher.setDiscountType(DiscountType.FIXED);
        voucher.setDiscountValue(valueOf(100000));
        assertThat(VoucherMath.discount(voucher, List.of(valueOf(23000)))).isEqualByComparingTo("23000");
    }

    @Test
    void deterministicRoundingAssignsLargestRemaindersThenLowerIds() {
        var split = VoucherMath.split(valueOf(2), Map.of(3L,TEN,1L,TEN,2L,TEN));
        assertThat(split).containsEntry(1L,ONE).containsEntry(2L,ONE).containsEntry(3L,ZERO);
        var uneven = VoucherMath.split(ONE, Map.of(1L,TEN,2L,valueOf(12)));
        assertThat(uneven).containsEntry(1L,ZERO).containsEntry(2L,ONE);
        var fractional = VoucherMath.split(new BigDecimal("0.03"),
                Map.of(1L,new BigDecimal("0.01"),2L,new BigDecimal("0.03")));
        assertThat(fractional).containsEntry(1L,new BigDecimal("0.01")).containsEntry(2L,new BigDecimal("0.02"));
    }
}
