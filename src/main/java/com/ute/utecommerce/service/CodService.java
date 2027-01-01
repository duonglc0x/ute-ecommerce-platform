package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class CodService {
    private final OrderRepository orders;
    private final ShopOrderRepository parcels;
    private final PaymentRepository payments;
    private final CodReceiptRepository receipts;
    private final UserRepository users;
    private final AuditLogService audit;
    private final OperationNotifications notifications;
    private final OrderCancelRequestRepository requests;

    // Shipping must lock the parent order before its parcels. Only a trusted collector may confirm cash.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void collect(Long orderId, Long parcelId, BigDecimal amount) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Long actor) ||
                auth.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())
                        || "ROLE_MANAGER".equals(a.getAuthority()))) {
            throw new ResponseStatusException(FORBIDDEN, "Bạn không có quyền xác nhận thu tiền.");
        }
        var order = orders.findLockedById(orderId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        var all = parcels.findLockedByOrder_IdOrderByIdAsc(orderId);
        var parcel = all.stream().filter(p -> p.getId().equals(parcelId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        OrderRules.requireOperator(parcel, actor);
        if (parcel.getStatus() != ShopOrderStatus.DELIVERED ||
                requests.existsByShopOrder_IdAndStatus(parcelId, OrderCancelRequestStatus.PENDING)) {
            throw new ResponseStatusException(CONFLICT, "Chỉ thu COD cho kiện hàng đã giao.");
        }
        if (amount == null || amount.compareTo(parcel.getTotalAmount()) != 0) {
            throw new ResponseStatusException(CONFLICT, "Số tiền thu chưa khớp với đơn của shop.");
        }
        var payment = pending(order);
        if (receipts.findByPayment_IdOrderByIdAsc(payment.getId()).stream()
                .anyMatch(r -> r.getShopOrder().getId().equals(parcelId))) {
            throw new ResponseStatusException(CONFLICT, "Đã ghi nhận tiền của kiện hàng này.");
        }
        var receipt = new CodReceipt();
        receipt.setPayment(payment);
        receipt.setShopOrder(parcel);
        receipt.setCollectedBy(users.getReferenceById(actor));
        receipt.setAmount(parcel.getTotalAmount());
        receipt.setCollectedAt(TokenService.now());
        receipts.save(receipt);
        reconcile(payment, all);
        audit.record(actor, "COD_COLLECTED", "COD", receipt.getId(), "PENDING", "SUCCESS", null);
        notifications.order(parcel, "COD_COLLECTED");
    }

    Payment pending(Order order) {
        var pending = payments.findByOrder_IdAndStatus(order.getId(), PaymentStatus.PENDING);
        if (!"COD".equals(order.getPaymentMethod()) || !"PENDING".equals(order.getPaymentStatus())
                || pending.size() != 1 || !"COD".equals(pending.getFirst().getMethod())) {
            throw new ResponseStatusException(CONFLICT, "Đơn không còn chờ thu COD.");
        }
        return pending.getFirst();
    }

    void reconcile(Payment payment, List<ShopOrder> all) {
        var active = all.stream().filter(s -> s.getStatus() != ShopOrderStatus.CANCELLED).toList();
        var collected = receipts.findByPayment_IdOrderByIdAsc(payment.getId());
        if (collected.stream().anyMatch(r -> r.getShopOrder().getStatus() == ShopOrderStatus.CANCELLED)) {
            throw new ResponseStatusException(CONFLICT, "Kiện đã thu cần đối soát trước khi hủy.");
        }
        var due = active.stream().map(ShopOrder::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        payment.setAmount(due);
        if (active.isEmpty()) {
            payment.setStatus(PaymentStatus.CANCELLED);
        } else if (collected.size() == active.size() && due.compareTo(collected.stream()
                .map(CodReceipt::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add)) == 0) {
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaidAt(TokenService.now());
        }
        payment.getOrder().setPaymentStatus(payment.getStatus().name());
    }
}
