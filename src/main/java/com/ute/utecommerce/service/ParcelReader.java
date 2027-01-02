package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.CustomerAccount.*;
import com.ute.utecommerce.dto.Fulfilment.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import static com.ute.utecommerce.constant.ShopOrderStatus.*;

/** Hydrate only the authorised page, in batches, using the original order snapshots. */
@Component
@RequiredArgsConstructor
class ParcelReader {
    private final EntityManager em;
    private final CustomerAccountRepository account;
    private final OrderStatusHistoryRepository history;
    private final ReviewRepository reviews;

    record Data(ShopOrder parcel, List<Line> lines, List<StatusEvent> history, Delivery delivery,
                List<Cancellation> requests, Refund refund, OrderRules.Funds funds, BigDecimal collected,
                LocalDateTime updatedAt) {
        boolean pending() {
            return requests.stream().anyMatch(r -> r.status() == OrderCancelRequestStatus.PENDING);
        }

        Parcel customer() {
            var p = parcel;
            boolean open = !pending() && funds.payable();
            return new Parcel(p.getShop().getName(), p.getShopOrderCode(), p.getStatus(),
                    delivery == null ? null : delivery.carrier(), delivery == null ? null : delivery.trackingNumber(),
                    lines, p.getShop().getId(), p.getSubtotal(), p.getShippingFee(),
                    p.getShopDiscount().add(p.getPlatformDiscount()), p.getTotalAmount(), p.getNote(), history,
                    p.getId(), updatedAt, delivery, refund == null ? null : refund.getStatus(),
                    refund == null ? null : refund.getAmount(), requests, funds.status(), open && p.getStatus() == PENDING,
                    open && OrderRules.allows(p.getStatus(), CANCELLED, true),
                    !pending() && funds.paid() && p.getStatus() == DELIVERED, delivery != null, pending());
        }

        ParcelView view(boolean includeAddress, boolean detail) {
            var p = parcel;
            var o = p.getOrder();
            String address = Stream.of(o.getAddressDetail(), o.getWard(), o.getDistrict(), o.getProvince())
                    .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(", "));
            boolean open = !pending() && funds.payable();
            var actor = OrderRules.currentActor();
            boolean seller = open && p.getShop().getOwner().getId().equals(actor);
            boolean operator = open && OrderRules.independentOperator(p, actor);
            return new ParcelView(p.getId(), o.getId(), o.getOrderCode(), p.getShopOrderCode(), p.getShop().getId(),
                    p.getShop().getName(), o.getCreatedAt(), updatedAt, p.getStatus(), o.getReceiverName(),
                    includeAddress ? o.getReceiverPhone() : null, includeAddress ? address : null, o.getPaymentMethod(),
                    funds.status(), lines.stream().mapToLong(Line::quantity).sum(), p.getSubtotal(), p.getShippingFee(),
                    p.getShopDiscount(), p.getPlatformDiscount(), p.getTotalAmount(), p.getCommissionAmount(),
                    p.getSellerRevenue(), detail ? p.getNote() : null, detail ? lines : List.of(), history, delivery,
                    refund == null ? null : refund.getStatus(), refund == null ? null : refund.getAmount(),
                    detail ? requests : List.of(), seller && p.getStatus() == PENDING, seller && p.getStatus() == CONFIRMED,
                    seller && p.getStatus() == PROCESSING && delivery == null,
                    operator && p.getStatus() == DELIVERED && "COD".equals(o.getPaymentMethod()),
                    operator && p.getStatus() == SHIPPING && delivery != null, pending());
        }
    }

    static Cancellation cancellation(OrderCancelRequest c) {
        var p = c.getShopOrder();
        var o = p.getOrder();
        return new Cancellation(c.getId(), o.getId(), p.getId(), o.getOrderCode(), p.getShopOrderCode(),
                p.getShop().getName(), c.getRequestedBy().getFullName(), c.getReason(), c.getStatus(), c.getCreatedAt(),
                c.getReviewedAt(), c.getReviewedBy() == null ? null : c.getReviewedBy().getFullName(), c.getResponseNote(),
                c.getStatus() == OrderCancelRequestStatus.PENDING && !c.getRequestedBy().getId().equals(OrderRules.currentActor()));
    }

    static Delivery shipment(Shipment s, List<TrackingEvent> events) {
        return new Delivery(s.getId(), s.getProvider().getName(), s.getTrackingNumber(), s.getStatus(),
                s.getShippingFee(), s.getShippedAt(), s.getDeliveredAt(), events);
    }

    static TrackingEvent tracking(ShipmentTracking t) {
        return new TrackingEvent(t.getStatus(), t.getLocation(), t.getDescription(), t.getEventAt());
    }

    private <T> List<T> batch(String query, Class<T> type, List<Long> ids) {
        return em.createQuery(query, type).setParameter("ids", ids).getResultList();
    }

    List<Data> read(List<ShopOrder> parcels, boolean detail, boolean customer) {
        if (parcels.isEmpty()) return List.of();
        var ids = parcels.stream().map(ShopOrder::getId).toList();
        var orderIds = parcels.stream().map(p -> p.getOrder().getId()).distinct().toList();
        Map<Long,Payment> payments = new HashMap<>();
        for (var p : batch("from Payment p where p.order.id in :ids order by p.createdAt desc, p.id desc",
                Payment.class, orderIds)) payments.putIfAbsent(p.getOrder().getId(), p);
        Map<Long,CodReceipt> receipts = new HashMap<>();
        for (var c : batch("from CodReceipt c where c.shopOrder.id in :ids", CodReceipt.class, ids)) {
            receipts.put(c.getShopOrder().getId(), c);
        }
        Map<Long,Refund> refunds = new HashMap<>();
        for (var f : batch("from Refund f where f.shopOrder.id in :ids order by f.id desc", Refund.class, ids)) {
            refunds.putIfAbsent(f.getShopOrder().getId(), f);
        }
        Map<Long,List<Cancellation>> requests = new HashMap<>();
        for (var c : batch("""
                select c from OrderCancelRequest c join fetch c.requestedBy left join fetch c.reviewedBy
                where c.shopOrder.id in :ids order by c.id desc
                """, OrderCancelRequest.class, ids)) {
            requests.computeIfAbsent(c.getShopOrder().getId(), k -> new ArrayList<>()).add(cancellation(c));
        }
        Map<Long,List<StatusEvent>> timeline = new HashMap<>();
        Map<Long,List<TrackingEvent>> events = new HashMap<>();
        if (detail) {
            for (var h : history.findByShopOrder_IdInOrderByCreatedAtAscIdAsc(ids)) {
                timeline.computeIfAbsent(h.getShopOrder().getId(), k -> new ArrayList<>())
                        .add(new StatusEvent(h.getOldStatus(), h.getNewStatus(), h.getNote(), h.getCreatedAt()));
            }
            for (var t : batch("""
                    from ShipmentTracking t where t.shipment.shopOrder.id in :ids order by t.eventAt, t.id
                    """, ShipmentTracking.class, ids)) {
                events.computeIfAbsent(t.getShipment().getId(), k -> new ArrayList<>()).add(tracking(t));
            }
        }
        Map<Long,Shipment> shipments = new HashMap<>();
        account.shipments(ids).forEach(s -> shipments.put(s.getShopOrder().getId(), s));
        Map<Long,Long> reviewIds = customer ? reviews.linksForParcels(ids).stream()
                .collect(Collectors.toMap(ReviewRepository.Link::getItemId, ReviewRepository.Link::getReviewId)) : Map.of();
        Map<Long,List<Line>> lines = new HashMap<>();
        for (var item : account.lines(ids)) {
            var parcel = item.getShopOrder();
            var state = ReviewService.eligibility(parcel.getStatus(), reviewIds.get(item.getId()));
            lines.computeIfAbsent(parcel.getId(), key -> new ArrayList<>()).add(new Line(
                    item.getProductName(), item.getVariantName(), item.getSku(), item.getImageUrl(),
                    item.getUnitPrice(), item.getQuantity(), item.getTotalPrice(), item.getId(),
                    customer && state.canReview(), state.reviewed(), state.reviewId()));
        }
        return parcels.stream().map(p -> {
            Long id = p.getId();
            var s = shipments.get(id);
            var receipt = receipts.get(id);
            var cancellations = requests.getOrDefault(id, List.of());
            var updated = Stream.of(p.getUpdatedAt(), s == null ? null : s.getUpdatedAt(),
                    cancellations.isEmpty() ? null : cancellations.getFirst().createdAt(),
                    cancellations.isEmpty() ? null : cancellations.getFirst().reviewedAt(),
                    receipt == null ? null : receipt.getCollectedAt().atOffset(java.time.ZoneOffset.UTC)
                            .atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime())
                    .filter(Objects::nonNull).max(LocalDateTime::compareTo).orElse(p.getCreatedAt());
            return new Data(p, lines.getOrDefault(id, List.of()), timeline.getOrDefault(id, List.of()),
                    s == null ? null : shipment(s, events.getOrDefault(s.getId(), List.of())),
                    cancellations, refunds.get(id), OrderRules.funds(p, payments.get(p.getOrder().getId()), receipt),
                    receipt == null ? BigDecimal.ZERO : receipt.getAmount(), updated);
        }).toList();
    }
}
