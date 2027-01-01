package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.entity.*;
import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.constant.ShopOrderStatus.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

final class OrderRules {
    private OrderRules() {}

    static Long currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Long id ? id : null;
    }

    static boolean independentOperator(ShopOrder parcel, Long actor) {
        return actor != null && !actor.equals(parcel.getOrder().getUser().getId())
                && !actor.equals(parcel.getShop().getOwner().getId());
    }

    static void requireOperator(ShopOrder parcel, Long actor) {
        if (!independentOperator(parcel, actor)) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "Cần người quản lý khác xử lý vận chuyển và thu hộ cho đơn của bạn.");
        }
    }

    static boolean allows(ShopOrderStatus from, ShopOrderStatus to, boolean pendingRequest) {
        if (pendingRequest) return to == CANCELLED && (from == CONFIRMED || from == PROCESSING);
        return switch (from) {
            case PENDING -> to == CONFIRMED || to == CANCELLED;
            case CONFIRMED -> to == PROCESSING;
            case PROCESSING -> to == SHIPPING;
            case SHIPPING -> to == DELIVERED;
            case DELIVERED -> to == COMPLETED;
            default -> false;
        };
    }

    static String aggregate(List<ShopOrderStatus> states) {
        if (states.isEmpty()) return "Chưa có đơn cửa hàng";
        if (states.contains(CANCELLED)) return states.stream().allMatch(CANCELLED::equals) ? "Đã hủy" : "Hủy một phần";
        if (states.contains(RETURNED)) return states.stream().allMatch(RETURNED::equals) ? "Đã trả hàng" : "Trả hàng một phần";
        if (states.contains(COMPLETED)) return states.stream().allMatch(COMPLETED::equals) ? "Hoàn thành" : "Hoàn thành một phần";
        if (states.contains(DELIVERED)) return states.stream().allMatch(DELIVERED::equals) ? "Đã giao hàng" : "Giao một phần";
        if (states.contains(SHIPPING)) return "Đang giao hàng";
        if (states.contains(PROCESSING) || states.contains(CONFIRMED)) return "Đang xử lý";
        return "Chờ xác nhận";
    }

    // The shared payment may still be pending while another shop's parcel is complete.
    record Funds(boolean payable, boolean paid, boolean qrPending, String status) {}

    static Funds funds(ShopOrder parcel, Payment payment, CodReceipt receipt) {
        Order order = parcel.getOrder();
        boolean valid = payment != null && payment.getOrder().getId().equals(order.getId())
                && payment.getMethod().equals(order.getPaymentMethod())
                && payment.getStatus().name().equals(order.getPaymentStatus());
        boolean cod = "COD".equals(order.getPaymentMethod());
        boolean pending = valid && "PENDING".equals(order.getPaymentStatus());
        boolean success = valid && "SUCCESS".equals(order.getPaymentStatus());
        boolean cash = cod && (success || pending) && receipt != null
                && parcel.getId().equals(receipt.getShopOrder().getId())
                && payment.getId().equals(receipt.getPayment().getId())
                && receipt.getAmount().compareTo(parcel.getTotalAmount()) == 0;
        boolean qr = valid && "VIETQR".equals(order.getPaymentMethod())
                && payment.getAmount().compareTo(order.getTotalAmount()) == 0;
        boolean paid = cash || (qr && success);
        boolean payable = (cod && pending && receipt == null) || (qr && success);
        String status = paid ? "SUCCESS" : parcel.getStatus() == CANCELLED ? "CANCELLED"
                : cod && success ? "PENDING" : order.getPaymentStatus();
        return new Funds(payable, paid, qr && pending, status);
    }

    static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(CONFLICT, reason);
    }

    static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Không tìm thấy đơn hàng hoặc yêu cầu phù hợp.");
    }
}
