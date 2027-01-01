package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import static com.ute.utecommerce.service.OrderRules.*;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class OrderLocks {
    private final EntityManager em;
    private final OrderRepository orders;
    private final ShopOrderRepository parcels;
    private final OrderCancelRequestRepository requests;
    private final PaymentRepository payments;
    private final CodReceiptRepository receipts;
    private final SellerAccess access;

    record Group(Order order, List<ShopOrder> all) {
        ShopOrder parcel(long id) {
            return all.stream().filter(p -> p.getId() == id).findFirst().orElseThrow(OrderRules::missing);
        }
        void customer(Long actor) {
            if (!order.getUser().getId().equals(actor)) throw missing();
        }
    }

    // Never put a stale parcel, shipment or request in the persistence context before acquiring the parent lock.
    Group byParcel(Long id) {
        return byOrder(scalar("select p.order.id from ShopOrder p where p.id = :id", id));
    }

    Long shipmentParcel(Long id) {
        return scalar("select s.shopOrder.id from Shipment s where s.id = :id", id);
    }

    Long requestParcel(Long id) {
        return scalar("select c.shopOrder.id from OrderCancelRequest c where c.id = :id", id);
    }

    private Long scalar(String query, Long id) {
        return em.createQuery(query, Long.class).setParameter("id", id).getResultList().stream()
                .findFirst().orElseThrow(OrderRules::missing);
    }

    Group byOrder(Long id) {
        var order = orders.findLockedById(id).orElseThrow(OrderRules::missing);
        return new Group(order, parcels.findLockedByOrder_IdOrderByIdAsc(id));
    }

    void seller(Long actor, ShopOrder parcel) {
        if (!access.orderShop(actor).getId().equals(parcel.getShop().getId())) throw missing();
    }

    void checkOpen(ShopOrder parcel) {
        if (requests.existsByShopOrder_IdAndStatus(parcel.getId(), OrderCancelRequestStatus.PENDING)) {
            throw conflict("Cần xử lý yêu cầu hủy trước khi tiếp tục.");
        }
    }

    Payment payment(Order order) {
        var rows = payments.findByOrder_IdOrderByCreatedAtDescIdDesc(order.getId());
        if (rows.isEmpty()) throw conflict("Không tìm thấy giao dịch thanh toán.");
        return rows.getFirst();
    }

    Funds funds(ShopOrder parcel, Payment payment) {
        var receipt = receipts.findByShopOrder_Id(parcel.getId()).orElse(null);
        return OrderRules.funds(parcel, payment, receipt);
    }

    void fulfil(ShopOrder parcel, ShopOrderStatus expected) {
        if (parcel.getStatus() != expected) throw conflict("Trạng thái đơn hàng không phù hợp.");
        checkOpen(parcel);
        if (!funds(parcel, payment(parcel.getOrder())).payable()) {
            throw conflict("Thanh toán chưa đủ điều kiện để xử lý đơn hàng.");
        }
    }
}
