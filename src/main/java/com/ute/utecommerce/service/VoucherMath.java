package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.entity.Voucher;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.springframework.web.server.ResponseStatusException;
import static java.math.BigDecimal.ZERO;
import static org.springframework.http.HttpStatus.CONFLICT;

final class VoucherMath {
    private VoucherMath() {}

    static BigDecimal discount(Voucher voucher, Collection<BigDecimal> amounts) {
        var eligible = amounts.stream().reduce(ZERO, BigDecimal::add);
        if (eligible.signum() <= 0) {
            throw new ResponseStatusException(CONFLICT, "Mã giảm giá không áp dụng cho sản phẩm này.");
        }
        if (eligible.compareTo(voucher.getMinOrderValue()) < 0) {
            throw new ResponseStatusException(CONFLICT, "Đơn hàng chưa đạt giá trị tối thiểu.");
        }
        var amount = voucher.getDiscountValue();
        if (voucher.getDiscountType() == DiscountType.PERCENT) {
            amount = eligible.multiply(amount).movePointLeft(2).setScale(0, RoundingMode.HALF_UP);
        }
        if (voucher.getMaxDiscount() != null) amount = amount.min(voucher.getMaxDiscount());
        if (amount.signum() <= 0) throw new ResponseStatusException(CONFLICT, "Giá trị giảm phải lớn hơn 0.");
        return amount.min(eligible);
    }

    // Largest remainder method. Break ties by ascending shop/cart item ID, independent of request order.
    static Map<Long,BigDecimal> split(BigDecimal discount, Map<Long,BigDecimal> weights) {
        int scale = discount.stripTrailingZeros().scale() > 0 ||
                weights.values().stream().anyMatch(w -> w.stripTrailingZeros().scale() > 0) ? 2 : 0;
        var unit = BigDecimal.ONE.movePointLeft(scale);
        var total = weights.values().stream().reduce(ZERO, BigDecimal::add);
        var allocated = new TreeMap<Long,BigDecimal>();
        var fractions = new HashMap<Long,BigDecimal>();
        var remaining = discount;
        for (var e : weights.entrySet()) {
            var numerator = discount.multiply(e.getValue());
            var share = numerator.divide(total, scale, RoundingMode.DOWN);
            allocated.put(e.getKey(), share);
            fractions.put(e.getKey(), numerator.subtract(share.multiply(total)));
            remaining = remaining.subtract(share);
        }
        allocated.keySet().stream()
                .sorted(Comparator.<Long,BigDecimal>comparing(fractions::get).reversed().thenComparingLong(id -> id))
                .limit(remaining.movePointRight(scale).longValueExact())
                .forEach(id -> allocated.merge(id, unit, BigDecimal::add));
        return allocated;
    }
}
