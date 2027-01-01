package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.constant.ShopOrderStatus.*;
import static com.ute.utecommerce.service.OrderRules.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class CancellationService {
    private static final String CUSTOMER = "hasRole('CUSTOMER') and #actor == principal";
    private final OrderLocks locks;
    private final OrderLifecycle lifecycle;
    private final OrderCancelRequestRepository requests;
    private final PaymentService payments;
    private final PaymentSessionRepository sessions;
    private final VoucherService vouchers;
    private final UserRepository users;
    private final RefundRepository refunds;
    private final AuditLogService audit;
    private final OperationNotifications notifications;

    @PreAuthorize(CUSTOMER)
    public void cancel(Long actor, Long parcelId, String reason) {
        var group = locks.byParcel(parcelId);
        group.customer(actor);
        var parcel = group.parcel(parcelId);
        locks.fulfil(parcel, PENDING);
        cancelParcel(actor, group, parcel, reason.strip(), false);
    }

    // A common unpaid QR can only be closed as a whole. Never reinterpret a stale request as a paid cancellation.
    @PreAuthorize(CUSTOMER)
    public void closeQr(Long actor, Long orderId, String reason) {
        var group = locks.byOrder(orderId);
        group.customer(actor);
        var order = group.order();
        var payment = locks.payment(order);
        if (group.all().isEmpty() || !locks.funds(group.all().getFirst(), payment).qrPending()
                || group.all().stream().anyMatch(p -> p.getStatus() != PENDING)) {
            throw conflict("Chỉ hủy toàn bộ khi VietQR chưa thanh toán và tất cả cửa hàng đang chờ xác nhận.");
        }
        group.all().forEach(locks::checkOpen);
        var session = sessions.findBySessionCode(payment.getTransactionCode())
                .filter(s -> s.getPayment().getId().equals(payment.getId()) && "PENDING".equals(s.getStatus()))
                .orElseThrow(() -> conflict("Phiên thanh toán đã đóng."));
        session.setStatus("CANCELLED");
        payment.setStatus(PaymentStatus.CANCELLED);
        order.setPaymentStatus("CANCELLED");
        lifecycle.cancel(group.all(), actor, reason.strip(), false);
        vouchers.releaseCancelled(order, group.all());
    }

    @PreAuthorize(CUSTOMER)
    public void request(Long actor, Long parcelId, String reason) {
        var group = locks.byParcel(parcelId);
        group.customer(actor);
        var parcel = group.parcel(parcelId);
        locks.checkOpen(parcel);
        reviewable(parcel);
        var request = new OrderCancelRequest();
        request.setShopOrder(parcel);
        request.setRequestedBy(group.order().getUser());
        request.setReason(reason.strip());
        requests.save(request);
        notifications.order(parcel, "CANCELLATION_REQUESTED");
    }

    private void reviewable(ShopOrder parcel) {
        if (!allows(parcel.getStatus(), CANCELLED, true)
                || !locks.funds(parcel, locks.payment(parcel.getOrder())).payable()) {
            throw conflict("Đơn hàng không còn đủ điều kiện yêu cầu hủy.");
        }
    }

    @PreAuthorize("hasRole('SELLER') and #actor == principal")
    public void sellerReview(Long actor, Long id, boolean approve, String response) {
        review(actor, id, approve, response, true);
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN') and #actor == principal")
    public void managerReview(Long actor, Long id, boolean approve, String response) {
        review(actor, id, approve, response, false);
    }

    private void review(Long actor, Long id, boolean approve, String response, boolean seller) {
        var parcelId = locks.requestParcel(id);
        var group = locks.byParcel(parcelId);
        var parcel = group.parcel(parcelId);
        if (seller) locks.seller(actor, parcel);
        var request = requests.findById(id).filter(r -> r.getShopOrder().getId().equals(parcelId))
                .orElseThrow(OrderRules::missing);
        if (actor.equals(request.getRequestedBy().getId())) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "Bạn không thể tự xử lý yêu cầu hủy của mình.");
        }
        if (request.getStatus() != OrderCancelRequestStatus.PENDING) throw conflict("Yêu cầu đã được xử lý.");
        reviewable(parcel);
        if (!approve && (response == null || response.isBlank())) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập lý do từ chối.");
        }
        request.setResponseNote(response == null ? null : response.strip());
        request.setReviewedAt(LocalDateTime.now());
        request.setReviewedBy(users.getReferenceById(actor));
        request.setStatus(approve ? OrderCancelRequestStatus.APPROVED : OrderCancelRequestStatus.REJECTED);
        if (approve) cancelParcel(actor, group, parcel, request.getReason(), true);
        String action = "CANCELLATION_" + request.getStatus();
        audit.record(actor, action, "CANCELLATION", id, "PENDING", request.getStatus().name(), null);
        notifications.order(parcel, action);
    }

    private void cancelParcel(Long actor, OrderLocks.Group group, ShopOrder parcel, String reason, boolean approved) {
        lifecycle.cancel(List.of(parcel), actor, reason, approved);
        if ("COD".equals(group.order().getPaymentMethod())) {
            payments.afterCodCancellation(group.order().getId());
        } else {
            vouchers.releaseCancelled(group.order(), group.all());
            if (parcel.getTotalAmount().signum() > 0) refund(actor, parcel, reason);
        }
    }

    private void refund(Long actor, ShopOrder parcel, String reason) {
        var payment = locks.payment(parcel.getOrder());
        var existing = refunds.findByPayment_IdOrderByCreatedAtDescIdDesc(payment.getId());
        var reserved = existing.stream().map(Refund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (payment.getStatus() != PaymentStatus.SUCCESS || !"VIETQR".equals(payment.getMethod())
                || reserved.add(parcel.getTotalAmount()).compareTo(payment.getAmount()) > 0
                || existing.stream().anyMatch(r -> r.getShopOrder().getId().equals(parcel.getId()))) {
            throw conflict("Khoản hoàn đã tồn tại hoặc vượt số tiền đã thanh toán.");
        }
        var refund = new Refund();
        refund.setShopOrder(parcel);
        refund.setPayment(payment);
        refund.setAmount(parcel.getTotalAmount());
        refund.setReason(reason);
        refund.setRefundCode("CANCEL-" + parcel.getShopOrderCode());
        refunds.save(refund);
        audit.record(actor, "REFUND_REQUESTED", "REFUND", refund.getId(), null, "PENDING", null);
        notifications.order(parcel, "REFUND_REQUESTED");
    }
}
