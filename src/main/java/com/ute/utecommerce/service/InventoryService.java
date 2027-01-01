package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Inventory.*;
import com.ute.utecommerce.entity.InventoryTransaction;
import com.ute.utecommerce.entity.OrderItem;
import com.ute.utecommerce.entity.ProductVariant;
import com.ute.utecommerce.repository.InventoryTransactionRepository;
import com.ute.utecommerce.repository.ProductVariantRepository;
import com.ute.utecommerce.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryService {
    private static final int PAGE_SIZE = 20;
    private final OperationNotifications notifications;
    private final SellerAccess seller;
    private final ProductVariantRepository variants;
    private final InventoryTransactionRepository transactions;
    private final UserRepository users;

    public Results<Item> list(Long actor, String query, int page) {
        Long shopId = seller.requireShop(actor).getId();
        var data = variants.searchInventory(shopId, query.strip(), pageRequest(page)).map(InventoryService::item);
        return new Results<>(data.getContent(), data.getTotalPages(), data.getTotalElements());
    }

    public Results<Movement> history(Long actor, Long id, int page) {
        Long shopId = seller.requireShop(actor).getId();
        if (!variants.existsByIdAndProduct_Shop_IdAndProduct_DeletedAtIsNull(id, shopId)) {
            throw new ResponseStatusException(NOT_FOUND, "Không tìm thấy biến thể.");
        }
        var newestFirst = pageRequest(page).withSort(Sort.Direction.DESC, "createdAt", "id");
        var data = transactions.findByVariant_Id(id, newestFirst).map(t ->
                new Movement(t.getId(), t.getTransactionType(), t.getQuantityDelta(), t.getStockBefore(),
                        t.getStockAfter(), t.getNote(), t.getCreatedAt()));
        return new Results<>(data.getContent(), data.getTotalPages(), data.getTotalElements());
    }

    // Called only for a newly saved variant, in the same transaction as product creation or editing.
    @Transactional(propagation = Propagation.MANDATORY)
    public void openingStock(ProductVariant variant, int quantity, Long actor) {
        if (quantity < 0) throw new ResponseStatusException(BAD_REQUEST, "Tồn đầu kỳ không được âm.");
        if (quantity == 0) return;
        if (variant.getVersion() != 0 || variant.getStockQuantity() != 0) {
            throw new ResponseStatusException(CONFLICT, "Chỉ được nhập tồn đầu kỳ cho biến thể mới.");
        }
        recordChange(variant, quantity, actor, "INITIAL", null, null);
    }

    @Transactional
    public Item adjust(Long actor, Long id, Adjustment body) {
        Long shopId = seller.requireShop(actor).getId();
        ProductVariant variant = variants.lockInventory(shopId, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy biến thể."));
        if (!variant.getVersion().equals(body.version())) {
            throw new ResponseStatusException(CONFLICT, "Tồn kho đã thay đổi. Vui lòng tải lại trước khi điều chỉnh.");
        }
        int delta = body.delta().intValueExact();
        if (delta == 0) throw new ResponseStatusException(BAD_REQUEST, "Số lượng điều chỉnh phải khác 0.");
        String note = body.note() == null || body.note().isBlank() ? null : body.note().strip();
        recordChange(variant, delta, actor, "ADJUSTMENT", note, null);
        return item(variant);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void sale(OrderItem line, Long actor) {
        recordChange(line.getVariant(), -line.getQuantity(), actor, "SALE", "Đặt hàng " + line.getShopOrder().getOrder().getPaymentMethod(), line);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(OrderItem line, Long actor) {
        boolean expired = actor == null;
        recordChange(line.getVariant(), line.getQuantity(), actor, expired ? "QR_EXPIRED" : "ORDER_CANCELLED",
                expired ? "Hết hạn thanh toán VietQR" : "Hủy đơn " + line.getShopOrder().getShopOrderCode(), line);
    }

    private void recordChange(ProductVariant variant, int delta, Long actor, String type, String note, OrderItem line) {
        int before = variant.getStockQuantity();
        long after = (long) before + delta;
        if (after < variant.getReservedQuantity()) {
            throw new ResponseStatusException(CONFLICT, "Số lượng xuất vượt quá tồn kho khả dụng.");
        }
        if (after > Integer.MAX_VALUE) {
            throw new ResponseStatusException(BAD_REQUEST, "Tồn kho vượt quá giới hạn cho phép.");
        }
        variant.setStockQuantity((int) after);
        int threshold = variant.getReservedQuantity() + 5;
        if (before > threshold && after <= threshold) notifications.lowStock(variant);
        InventoryTransaction entry = new InventoryTransaction();
        entry.setVariant(variant);
        entry.setOrderItem(line);
        if (actor != null) entry.setCreatedBy(users.getReferenceById(actor));
        entry.setTransactionType(type);
        entry.setStockBefore(before);
        entry.setQuantityDelta(delta);
        entry.setStockAfter((int) after);
        entry.setNote(note);
        transactions.saveAndFlush(entry); // Also writes the managed variant and updates its version.
    }

    private static PageRequest pageRequest(int page) {
        if (page < 0 || page > Integer.MAX_VALUE / PAGE_SIZE) {
            throw new ResponseStatusException(BAD_REQUEST, "Số trang không hợp lệ.");
        }
        return PageRequest.of(page, PAGE_SIZE);
    }

    private static Item item(ProductVariant v) {
        return new Item(v.getId(), v.getProduct().getId(), v.getProduct().getName(), v.getSku(), v.getName(),
                v.getImageUrl(), v.getStockQuantity(), v.getReservedQuantity(),
                v.getStockQuantity() - v.getReservedQuantity(), v.getStatus(), v.getVersion());
    }
}
