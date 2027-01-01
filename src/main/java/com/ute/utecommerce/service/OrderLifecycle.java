package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static com.ute.utecommerce.constant.ShopOrderStatus.*;
import static com.ute.utecommerce.service.OrderRules.conflict;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class OrderLifecycle {
    private final OrderStatusHistoryRepository history;
    private final UserRepository users;
    private final OperationNotifications notifications;
    private final ProductVariantRepository variants;
    private final InventoryService inventory;
    private final CustomerAccountRepository account;

    void created(ShopOrder parcel, Long buyer) {
        log(parcel, null, buyer, "Khách hàng đặt hàng thành công");
    }

    void advance(ShopOrder parcel, ShopOrderStatus next, Long actor, String note) {
        change(parcel, next, actor, note, false);
    }

    private void change(ShopOrder parcel, ShopOrderStatus next, Long actor, String note, boolean approved) {
        var before = parcel.getStatus();
        if (!OrderRules.allows(before, next, approved)) throw conflict("Trạng thái đơn hàng đã thay đổi.");
        parcel.setStatus(next);
        log(parcel, before, actor, note);
    }

    private void log(ShopOrder parcel, ShopOrderStatus before, Long actor, String note) {
        var row = new OrderStatusHistory();
        row.setShopOrder(parcel);
        if (actor != null) row.setChangedBy(users.getReferenceById(actor));
        row.setOldStatus(before == null ? null : before.name());
        row.setNewStatus(parcel.getStatus().name());
        row.setNote(note);
        history.save(row);
        String action = switch (parcel.getStatus()) {
            case PENDING -> "ORDER_CREATED";
            case SHIPPING -> "ORDER_SHIPPED";
            default -> "ORDER_" + parcel.getStatus();
        };
        notifications.order(parcel, action);
    }

    // Call only under the order and parcel locks. Expiry and voluntary cancellation share the same SKU lock order.
    void cancel(List<ShopOrder> targets, Long actor, String reason, boolean approved) {
        if (targets.isEmpty()) return;
        for (var parcel : targets) {
            if (!OrderRules.allows(parcel.getStatus(), CANCELLED, approved)) throw conflict("Đơn không thể hủy.");
        }
        var items = account.lines(targets.stream().map(ShopOrder::getId).toList());
        if (!items.isEmpty()) {
            var ids = items.stream().map(i -> i.getVariant().getId()).distinct().sorted().toList();
            if (variants.lockForCheckout(ids).size() != ids.size()) throw conflict("Thiếu SKU cần hoàn kho.");
            for (var item : items) inventory.restore(item, actor);
        }
        for (var parcel : targets) change(parcel, CANCELLED, actor, reason, approved);
    }
}
