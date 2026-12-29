package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.DiscountType;
import com.ute.utecommerce.constant.ShopStatus;
import com.ute.utecommerce.dto.Vouchers.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VoucherManagementService {
    private final SellerAccess sellers;
    private final ShopRepository shops;
    private final ProductRepository products;
    private final VoucherRepository vouchers;
    private final VoucherProductRepository links;
    private final VoucherUsageRepository usages;
    private final EntityManager em;

    private Shop scope(String area, Long actor) {
        return "admin".equals(area) ? null : sellers.requireShop(actor);
    }

    private static Long shopId(Shop shop) {
        return shop == null ? null : shop.getId();
    }

    public List<View> available(Long actor, Long shopId) {
        if (shopId != null && shops.findById(shopId).filter(s -> s.getStatus() == ShopStatus.ACTIVE).isEmpty()) {
            return List.of();
        }
        return views(actor, vouchers.available(actor, shopId, TokenService.now()));
    }

    public Results<View> list(String area, Long actor, String q, String status, int page) {
        Long shopId = shopId(scope(area, actor));
        var rows = vouchers.search(shopId, VoucherService.normalize(q), status, PageRequest.of(page, 12));
        return new Results<>(views(actor, rows.getContent()), page, rows.getTotalPages());
    }

    public View get(String area, Long actor, Long id) {
        return views(actor, List.of(owned(scope(area, actor), id, false))).getFirst();
    }

    private Voucher owned(Shop shop, Long id, boolean lock) {
        var row = lock ? vouchers.lockByIds(List.of(id)).stream().findFirst() : vouchers.findById(id);
        return row.filter(v -> Objects.equals(shopId(shop), shopId(v.getShop())))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy mã giảm giá."));
    }

    public Results<Usage> history(String area, Long actor, Long id, int page) {
        owned(scope(area, actor), id, false);
        var data = usages.findByVoucher_IdOrderByUsedAtDescIdDesc(id, PageRequest.of(page, 12));
        var rows = data.stream().map(u -> new Usage(u.getId(), u.getOrder().getOrderCode(),
                u.getShopOrder() == null ? null : u.getShopOrder().getShopOrderCode(),
                u.getDiscountAmount(), u.getStatus(), u.getUsedAt())).toList();
        return new Results<>(rows, page, data.getTotalPages());
    }

    @Transactional
    public View status(String area, Long actor, Long id, Status status) {
        var v = owned(scope(area, actor), id, true);
        v.setStatus(status.status());
        return views(actor, List.of(v)).getFirst();
    }

    @Transactional
    public View save(String area, Long actor, Long id, Edit edit) {
        var shop = scope(area, actor);
        var v = id == null ? new Voucher() : owned(shop, id, true);
        var code = VoucherService.normalize(edit.code());
        if (!code.matches("[A-Z0-9_-]{1,50}")) {
            throw new ResponseStatusException(BAD_REQUEST, "Mã chỉ được chứa chữ A-Z, số, dấu gạch ngang và gạch dưới.");
        }
        if (edit.startAt().getYear() < 1000 || edit.endAt().getYear() > 9999 ||
                !edit.endAt().isAfter(edit.startAt())) {
            throw new ResponseStatusException(BAD_REQUEST, "Thời gian kết thúc phải sau thời gian bắt đầu.");
        }
        if (edit.discountType() == DiscountType.PERCENT && edit.discountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(BAD_REQUEST, "Mức giảm phần trăm không được vượt quá 100%.");
        }
        if (vouchers.findByCode(code).filter(other -> !other.getId().equals(id)).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "Mã giảm giá đã tồn tại.");
        }
        v.setCode(code);
        v.setName(edit.name().strip());
        v.setShop(shop);
        v.setVoucherType(shop == null ? "PLATFORM" : "SHOP");
        v.setDiscountType(edit.discountType());
        v.setDiscountValue(edit.discountValue());
        v.setMaxDiscount(edit.maxDiscount());
        v.setMinOrderValue(edit.minOrderValue() == null ? BigDecimal.ZERO : edit.minOrderValue());
        v.setUsageLimit(edit.usageLimit());
        v.setPerUserLimit(edit.perUserLimit() == null ? 1 : edit.perUserLimit());
        v.setStartAt(edit.startAt());
        v.setEndAt(edit.endAt());
        if (edit.status() != null) v.setStatus(edit.status());
        vouchers.save(v);
        setProducts(v, edit.productIds() == null ? List.of() : edit.productIds());
        return views(actor, List.of(v)).getFirst();
    }

    private void setProducts(Voucher voucher, List<Long> ids) {
        var selected = ids.isEmpty() ? List.<Product>of() : products.findByIdIn(ids);
        if (selected.size() != ids.size() || selected.stream().anyMatch(p -> p.getDeletedAt() != null ||
                voucher.getShop() != null && !p.getShop().getId().equals(voucher.getShop().getId()))) {
            throw new ResponseStatusException(BAD_REQUEST, "Sản phẩm bị trùng, không tồn tại hoặc không thuộc cửa hàng.");
        }
        var existing = new HashSet<Long>();
        for (var link : links.findByVoucher_Id(voucher.getId())) {
            Long id = link.getProduct().getId();
            if (ids.contains(id)) existing.add(id);
            else links.delete(link);
        }
        for (var product : selected) {
            if (existing.contains(product.getId())) continue;
            var link = new VoucherProduct();
            link.setVoucher(voucher);
            link.setProduct(product);
            em.persist(link);
        }
    }

    private List<View> views(Long actor, List<Voucher> rows) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(Voucher::getId).toList();
        var counts = usages.totals(ids, actor).stream().collect(Collectors.toMap(
                VoucherUsageRepository.Totals::getVoucherId, VoucherUsageRepository.Totals::getUsed));
        var restrictions = links.productIds(ids);
        return rows.stream().map(v -> new View(v.getId(), v.getCode(), v.getName(), shopId(v.getShop()),
                v.getVoucherType(), v.getDiscountType(), v.getDiscountValue(), v.getMaxDiscount(),
                v.getMinOrderValue(), v.getUsageLimit(), v.getPerUserLimit(), v.getStartAt(), v.getEndAt(),
                v.getStatus(), restrictions.getOrDefault(v.getId(), List.of()), counts.getOrDefault(v.getId(), 0L))).toList();
    }
}
