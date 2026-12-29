package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.PaymentStatus;
import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.dto.Payments.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
public class PaymentService {
    private final OrderRepository orders;
    private final ShopOrderRepository parcels;
    private final PaymentRepository payments;
    private final PaymentSessionRepository sessions;
    private final CodReceiptRepository receipts;
    private final OrderItemRepository lines;
    private final OrderStatusHistoryRepository history;
    private final ProductVariantRepository variants;
    private final InventoryService inventory;
    private final VoucherService vouchers;
    private final CodService cod;
    private final VietQr qr;

    // Only called for a new order, never in the replay branch.
    @Transactional(propagation = Propagation.MANDATORY)
    public void open(Order order) {
        boolean transfer = "VIETQR".equals(order.getPaymentMethod());
        if (transfer && !qr.supports(order.getTotalAmount())) {
            throw new ResponseStatusException(CONFLICT, "Không thể mở phiên thanh toán VietQR.");
        }
        var payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setMethod(order.getPaymentMethod());
        String unique = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        payment.setTransactionCode(transfer ? "UTE" + unique.substring(0,20) : "PAY-" + unique);
        if (transfer) payment.setProvider("CASSO");
        payments.save(payment);
        if (transfer) {
            var session = new PaymentSession();
            session.setPayment(payment);
            session.setSessionCode(payment.getTransactionCode());
            session.setCheckoutUrl(qr.link(payment.getTransactionCode(), payment.getAmount()));
            session.setExpiresAt(TokenService.now().plusMinutes(qr.minutes()));
            sessions.save(session);
        }
    }

    String code(Long orderId) {
        var rows = payments.findByOrder_IdOrderByCreatedAtDescIdDesc(orderId);
        return rows.isEmpty() ? null : rows.getFirst().getTransactionCode();
    }

    // The parent row serializes COD, Casso, cancellations and expiry. Read only the scalar ID before locking.
    private Order lockByCode(String code) {
        return payments.orderIdForCode(code).flatMap(orders::findLockedById).orElse(null);
    }

    private boolean currentDestination(PaymentSession session, Payment payment) {
        return qr.supports(payment.getAmount()) &&
                qr.link(payment.getTransactionCode(), payment.getAmount()).equals(session.getCheckoutUrl());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String settle(String code, String providerTransactionId, BigDecimal amount, String accountNo) {
        var order = lockByCode(code);
        if (order == null || !"VIETQR".equals(order.getPaymentMethod())) return "UNKNOWN_CODE";
        var all = parcels.findLockedByOrder_IdOrderByIdAsc(order.getId());
        var session = sessions.findBySessionCode(code).orElse(null);
        if (session == null || !session.getPayment().getOrder().getId().equals(order.getId())) return "UNKNOWN_SESSION";
        var payment = session.getPayment();
        if (!"CASSO".equals(payment.getProvider()) || !code.equals(payment.getTransactionCode())
                || !"VIETQR".equals(payment.getMethod())) return "WRONG_PROVIDER";
        if (!qr.accountNo().equals(accountNo) || !currentDestination(session,payment)) return "WRONG_ACCOUNT";
        if (amount.signum() <= 0 || amount.compareTo(payment.getAmount()) != 0 ||
                amount.compareTo(order.getTotalAmount()) != 0) return "WRONG_AMOUNT";
        if ("EXPIRED".equals(session.getStatus())) return "LATE";
        if (!pending(session,order)) return "CLOSED";
        if (!session.getExpiresAt().isAfter(TokenService.now())) {
            cancelExpired(order,all,session);
            return "LATE";
        }
        if (all.isEmpty() || all.stream().anyMatch(p -> p.getStatus() != ShopOrderStatus.PENDING)) return "ORDER_CHANGED";
        if (payments.findByProviderAndProviderTransactionId("CASSO",providerTransactionId).isPresent()) return "DUPLICATE";
        payment.setProviderTransactionId(providerTransactionId);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setPaidAt(TokenService.now());
        order.setPaymentStatus("SUCCESS");
        session.setStatus("SUCCESS");
        return "SUCCESS";
    }

    private boolean pending(PaymentSession session, Order order) {
        return "PENDING".equals(session.getStatus()) && session.getPayment().getStatus() == PaymentStatus.PENDING
                && "PENDING".equals(order.getPaymentStatus());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void expire(String code) {
        var order = lockByCode(code);
        if (order == null || !"VIETQR".equals(order.getPaymentMethod())) return;
        var all = parcels.findLockedByOrder_IdOrderByIdAsc(order.getId());
        var session = sessions.findBySessionCode(code).orElse(null);
        if (session != null && session.getPayment().getOrder().getId().equals(order.getId())
                && pending(session, order) && !session.getExpiresAt().isAfter(TokenService.now())) {
            cancelExpired(order,all,session);
        }
    }

    private void cancelExpired(Order order, List<ShopOrder> all, PaymentSession session) {
        session.setStatus("EXPIRED");
        // Never restore a shipped parcel, even if another module violated the unpaid-order guard.
        if (all.stream().anyMatch(s -> s.getStatus() != ShopOrderStatus.PENDING && s.getStatus() != ShopOrderStatus.CANCELLED)) {
            session.getPayment().setStatus(PaymentStatus.FAILED);
            order.setPaymentStatus("FAILED");
            return;
        }
        var open = all.stream().filter(s -> s.getStatus() == ShopOrderStatus.PENDING).toList();
        var items = open.stream().flatMap(s -> lines.findByShopOrder_IdOrderByIdAsc(s.getId()).stream()).toList();
        if (!items.isEmpty()) {
            var ids = items.stream().map(i -> i.getVariant().getId()).distinct().sorted().toList();
            if (variants.lockForCheckout(ids).size() != ids.size()) throw new IllegalStateException("Thiếu SKU cần hoàn kho");
            items.forEach(inventory::restoreExpired);
        }
        for (var parcel : open) {
            parcel.setStatus(ShopOrderStatus.CANCELLED);
            var event = new OrderStatusHistory();
            event.setShopOrder(parcel);
            event.setOldStatus("PENDING");
            event.setNewStatus("CANCELLED");
            event.setNote("Hết hạn thanh toán VietQR");
            history.save(event);
        }
        vouchers.releaseCancelled(order,all);
        session.getPayment().setStatus(PaymentStatus.CANCELLED);
        order.setPaymentStatus("CANCELLED");
    }

    // Shipping owns cancellation and stock restoration. Invoke this hook in that same transaction.
    @Transactional(propagation = Propagation.MANDATORY)
    public void afterCodCancellation(Long orderId) {
        var order = orders.findLockedById(orderId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        var all = parcels.findLockedByOrder_IdOrderByIdAsc(orderId);
        if (!"COD".equals(order.getPaymentMethod())) {
            throw new ResponseStatusException(CONFLICT, "Chỉ đối soát hủy đơn COD tại đây.");
        }
        if ("CANCELLED".equals(order.getPaymentStatus())) return;
        if ("SUCCESS".equals(order.getPaymentStatus())) {
            // A retry after cancelling the last unpaid parcel is safe. Cancelling a paid parcel needs a refund.
            var paid = payments.findByOrder_IdAndStatus(orderId,PaymentStatus.SUCCESS);
            if (paid.size() != 1 || receipts.findByPayment_IdOrderByIdAsc(paid.getFirst().getId()).stream()
                    .anyMatch(r -> r.getShopOrder().getStatus() == ShopOrderStatus.CANCELLED)) {
                throw new ResponseStatusException(CONFLICT, "Kiện đã thu cần đối soát trước khi hủy.");
            }
            return;
        }
        cod.reconcile(cod.pending(order),all);
        vouchers.releaseCancelled(order,all);
    }

    private Transaction transaction(Payment p) {
        return new Transaction(p.getOrder().getId(), p.getOrder().getOrderCode(), p.getTransactionCode(),
                p.getMethod(), p.getStatus(), p.getAmount(), p.getPaidAt(), p.getProviderTransactionId());
    }

    @Transactional(readOnly = true)
    public Page list(int page) {
        var rows = payments.findAll(PageRequest.of(page,20,Sort.by("id").descending()));
        return new Page(rows.stream().map(this::transaction).toList(),page,rows.getTotalPages());
    }

    @Transactional(readOnly = true)
    public View view(Long actor, Long orderId, String code, boolean includeQr) {
        Long id = code == null ? orderId : payments.orderIdForCode(code)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        var order = orders.findByIdAndUser_Id(id,actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        var rows = payments.findByOrder_IdOrderByCreatedAtDescIdDesc(id);
        var p = rows.stream().filter(row -> code == null || row.getTransactionCode().equals(code))
                .findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        var session = "VIETQR".equals(p.getMethod()) ? sessions.findBySessionCode(p.getTransactionCode()).orElse(null) : null;
        var records = receipts.findByPayment_IdOrderByIdAsc(p.getId()).stream()
                .map(r -> new Receipt(r.getShopOrder().getId(),r.getAmount(),r.getCollectedAt())).toList();
        var collected = p.getStatus() == PaymentStatus.SUCCESS ? p.getAmount() :
                records.stream().map(Receipt::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean canPay = session != null && session.getPayment().getId().equals(p.getId()) && pending(session,order)
                && session.getExpiresAt().isAfter(TokenService.now()) && currentDestination(session,p)
                && parcels.findByOrder_IdOrderByIdAsc(id).stream().allMatch(s -> s.getStatus() == ShopOrderStatus.PENDING);
        boolean show = includeQr && canPay;
        return new View(id,order.getOrderCode(),p.getTransactionCode(),p.getMethod(),p.getStatus(),p.getAmount(),
                collected,p.getPaidAt(),session == null ? null : session.getExpiresAt(),canPay,
                rows.stream().map(this::transaction).toList(),records,show ? session.getCheckoutUrl() : null,
                show ? qr.bankName() : null,show ? qr.accountNo() : null,show ? qr.accountName() : null,
                show ? p.getTransactionCode() : null);
    }
}
