package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.dto.Checkout.Group;
import com.ute.utecommerce.dto.Vouchers.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static java.math.BigDecimal.ZERO;
import static org.springframework.http.HttpStatus.CONFLICT;

@Service
@RequiredArgsConstructor
public class VoucherService {
    private final VoucherRepository vouchers;
    private final VoucherUsageRepository usages;
    private final VoucherProductRepository products;

    static String normalize(String code) {
        return code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
    }

    // Checkout is read-only. Order creation owns the READ_COMMITTED transaction and holds locks through usage insertion.
    @Transactional(propagation = Propagation.MANDATORY)
    public Pricing price(Long actor, List<Group> groups, String platformCode, Map<Long,String> shopCodes, boolean lock) {
        var platform = normalize(platformCode);
        var codes = new LinkedHashSet<String>();
        for (String value : shopCodes.values()) {
            var code = normalize(value);
            if (!code.isEmpty() && !codes.add(code)) throw duplicate();
        }
        if (!platform.isEmpty() && !codes.add(platform)) throw duplicate();
        if (codes.isEmpty()) return new Pricing(List.of(), Map.of());

        // Read scalar IDs first to avoid managed stale objects after waiting for another buyer.
        var ids = vouchers.idsForCodes(codes);
        if (ids.size() != codes.size()) throw missing();
        var rows = lock ? vouchers.lockByIds(ids) : vouchers.findAllById(ids);
        var byCode = rows.stream().collect(Collectors.toMap(Voucher::getCode, Function.identity()));
        if (!byCode.keySet().equals(codes)) throw missing();
        var counts = usages.totals(ids, actor).stream()
                .collect(Collectors.toMap(VoucherUsageRepository.Totals::getVoucherId, Function.identity()));
        var now = TokenService.now();
        for (var v : rows) validate(v, counts.get(v.getId()), now);

        var restrictions = products.productIds(ids);
        var applied = new ArrayList<Applied>();
        var lineDiscounts = new TreeMap<Long,BigDecimal>();
        for (var group : groups) {
            var voucher = byCode.get(normalize(shopCodes.get(group.shopId())));
            if (voucher == null) continue;
            if (voucher.getShop() == null || !group.shopId().equals(voucher.getShop().getId())) throw wrongScope();
            if (voucher.getShop().getStatus() != com.ute.utecommerce.constant.ShopStatus.ACTIVE) {
                throw new ResponseStatusException(CONFLICT, "Cửa hàng đã ngừng hoạt động.");
            }
            var eligible = eligibleLines(group, restrictions.get(voucher.getId()), Map.of());
            var amount = VoucherMath.discount(voucher, eligible.values());
            lineDiscounts.putAll(VoucherMath.split(amount, eligible));
            applied.add(new Applied(voucher.getId(), voucher.getCode(), group.shopId(), amount,
                    Map.of(group.shopId(), amount)));
        }
        if (!platform.isEmpty()) {
            var voucher = byCode.get(platform);
            if (voucher.getShop() != null) throw wrongScope();
            var weights = new TreeMap<Long,BigDecimal>();
            for (var group : groups) {
                var lines = eligibleLines(group, restrictions.get(voucher.getId()), lineDiscounts);
                var sum = lines.values().stream().reduce(ZERO, BigDecimal::add);
                if (sum.signum() > 0) weights.put(group.shopId(), sum);
            }
            var amount = VoucherMath.discount(voucher, weights.values());
            applied.add(new Applied(voucher.getId(), voucher.getCode(), null, amount, VoucherMath.split(amount, weights)));
        }
        if (applied.size() != codes.size()) throw wrongScope();
        return new Pricing(applied, lineDiscounts);
    }

    private static Map<Long,BigDecimal> eligibleLines(Group group, List<Long> products, Map<Long,BigDecimal> discounts) {
        var lines = new TreeMap<Long,BigDecimal>();
        for (var item : group.items()) {
            if (products != null && !products.contains(item.productId())) continue;
            var amount = item.lineTotal().subtract(discounts.getOrDefault(item.cartItemId(), ZERO));
            if (amount.signum() > 0) lines.put(item.cartItemId(), amount);
        }
        return lines;
    }

    private static void validate(Voucher v, VoucherUsageRepository.Totals counts, LocalDateTime now) {
        if (!"ACTIVE".equals(v.getStatus())) throw new ResponseStatusException(CONFLICT, "Mã giảm giá đã bị vô hiệu hóa.");
        if (now.isBefore(v.getStartAt())) throw new ResponseStatusException(CONFLICT, "Mã giảm giá chưa đến thời gian áp dụng.");
        if (!now.isBefore(v.getEndAt())) throw new ResponseStatusException(CONFLICT, "Mã giảm giá đã hết hạn.");
        if (counts != null && v.getUsageLimit() != null && counts.getUsed() >= v.getUsageLimit()) {
            throw new ResponseStatusException(CONFLICT, "Mã giảm giá đã hết lượt sử dụng.");
        }
        if (counts != null && counts.getByActor() >= v.getPerUserLimit()) {
            throw new ResponseStatusException(CONFLICT, "Bạn đã sử dụng hết số lượt cho phép.");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordUsages(Order order, List<ShopOrder> parcels, List<Applied> applied) {
        for (var voucher : applied) {
            var usage = new VoucherUsage();
            usage.setVoucher(vouchers.getReferenceById(voucher.voucherId()));
            usage.setOrder(order);
            usage.setUser(order.getUser());
            if (voucher.shopId() != null) {
                usage.setShopOrder(parcels.stream().filter(p -> voucher.shopId().equals(p.getShop().getId()))
                        .findFirst().orElseThrow());
            }
            usage.setDiscountAmount(voucher.discountAmount());
            usages.save(usage);
        }
    }

    // Call with the parent order locked and ALL its parcels, after marking the affected parcels CANCELLED.
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseCancelled(Order order, List<ShopOrder> allParcels) {
        if (allParcels.isEmpty()) return;
        var active = usages.findByOrder_Id(order.getId()).stream().filter(u -> "APPLIED".equals(u.getStatus())).toList();
        if (active.isEmpty()) return;
        vouchers.lockByIds(active.stream().map(u -> u.getVoucher().getId()).sorted().toList());
        var cancelled = allParcels.stream().filter(p -> p.getStatus() == ShopOrderStatus.CANCELLED)
                .map(ShopOrder::getId).collect(Collectors.toSet());
        for (var usage : active) {
            boolean release = usage.getShopOrder() == null ? cancelled.size() == allParcels.size()
                    : cancelled.contains(usage.getShopOrder().getId());
            if (release) usage.setStatus("RELEASED");
        }
    }

    private static ResponseStatusException duplicate() {
        return new ResponseStatusException(CONFLICT, "Không thể dùng một mã giảm giá nhiều lần.");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(CONFLICT, "Mã giảm giá không tồn tại.");
    }

    private static ResponseStatusException wrongScope() {
        return new ResponseStatusException(CONFLICT, "Mã giảm giá không thuộc cửa hàng hoặc phạm vi đã chọn.");
    }
}
