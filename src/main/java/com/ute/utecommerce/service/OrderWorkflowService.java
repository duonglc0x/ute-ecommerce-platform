package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Fulfilment.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.time.LocalDateTime;
import java.util.*;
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
public class OrderWorkflowService {
    private static final String SELLER = "hasRole('SELLER') and #actor == principal";
    private final OrderLocks locks;
    private final OrderLifecycle lifecycle;
    private final ShippingProviderRepository providers;
    private final ShipmentRepository shipments;
    private final ShipmentTrackingRepository tracking;
    private final AuditLogService audit;

    @PreAuthorize(SELLER)
    public void confirm(Long actor, Long id) {
        var parcel = locks.byParcel(id).parcel(id);
        locks.seller(actor, parcel);
        locks.fulfil(parcel, PENDING);
        lifecycle.advance(parcel, CONFIRMED, actor, "Cửa hàng đã xác nhận đơn");
    }

    @PreAuthorize(SELLER)
    public void prepare(Long actor, Long id) {
        var parcel = locks.byParcel(id).parcel(id);
        locks.seller(actor, parcel);
        locks.fulfil(parcel, CONFIRMED);
        lifecycle.advance(parcel, PROCESSING, actor, "Cửa hàng đang chuẩn bị hàng");
    }

    @PreAuthorize(SELLER)
    public void ship(Long actor, Long id, Handover input) {
        var parcel = locks.byParcel(id).parcel(id);
        locks.seller(actor, parcel);
        locks.fulfil(parcel, PROCESSING);
        if (shipments.findByShopOrder_Id(id).isPresent()) throw conflict("Đơn đã có vận đơn.");
        var provider = providers.findById(input.providerId()).filter(p -> "ACTIVE".equals(p.getStatus()))
                .orElseThrow(() -> conflict("Đơn vị vận chuyển không còn hoạt động."));
        var shipment = new Shipment();
        shipment.setShopOrder(parcel);
        shipment.setProvider(provider);
        shipment.setTrackingNumber("UTEX" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        shipment.setStatus("IN_TRANSIT");
        shipment.setShippingFee(parcel.getShippingFee());
        shipment.setShippedAt(LocalDateTime.now());
        shipments.save(shipment);
        record(shipment, null, Objects.requireNonNullElse(clean(input.note()), "Đã nhận hàng từ cửa hàng"));
        lifecycle.advance(parcel, SHIPPING, actor, "Bàn giao cho " + provider.getName());
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private void record(Shipment shipment, String location, String description) {
        var event = new ShipmentTracking();
        event.setShipment(shipment);
        event.setStatus(shipment.getStatus());
        event.setLocation(location);
        event.setDescription(description);
        event.setEventAt(LocalDateTime.now());
        tracking.save(event);
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN') and #actor == principal")
    public void update(Long actor, Long shipmentId, String action, Update input) {
        var parcelId = locks.shipmentParcel(shipmentId);
        var parcel = locks.byParcel(parcelId).parcel(parcelId);
        requireOperator(parcel, actor);
        locks.fulfil(parcel, SHIPPING);
        var shipment = shipments.findByShopOrder_Id(parcelId).filter(s -> s.getId().equals(shipmentId))
                .orElseThrow(OrderRules::missing);
        String before = shipment.getStatus();
        String location = clean(input.location());
        String note = clean(input.description());
        if ("fail".equals(action) && note == null) throw new ResponseStatusException(BAD_REQUEST, "Cần lý do giao thất bại.");
        if ("tracking".equals(action) && note == null && location == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Vui lòng nhập vị trí hoặc diễn biến vận chuyển.");
        }
        var next = shipmentStep(before, action);
        if ("tracking".equals(action)) {
            // A retry may arrive after another scan. Allow the same depot again on a new delivery attempt.
            var events = tracking.findByShipment_IdOrderByEventAtAscIdAsc(shipmentId);
            for (var event : events.reversed()) {
                if (!before.equals(event.getStatus())) break;
                if (Objects.equals(location, event.getLocation()) && Objects.equals(note, event.getDescription())) return;
            }
            shipment.setUpdatedAt(LocalDateTime.now());
        }
        shipment.setStatus(next);
        if ("DELIVERED".equals(next)) {
            shipment.setDeliveredAt(LocalDateTime.now());
            lifecycle.advance(parcel, DELIVERED, actor, "Đã giao hàng thành công");
        }
        record(shipment, location, note);
        String operation = switch (action) {
            case "tracking" -> "SHIPMENT_TRACKING";
            case "retry" -> "SHIPMENT_RETRY";
            default -> "SHIPMENT_" + next;
        };
        audit.record(actor, operation, "SHIPMENT", shipmentId, before, next, null);
    }

    static String shipmentStep(String before, String action) {
        boolean moving = "IN_TRANSIT".equals(before) || "OUT_FOR_DELIVERY".equals(before);
        String next = switch (action) {
            case "tracking" -> moving ? before : null;
            case "fail" -> moving ? "FAILED" : null;
            case "out-for-delivery" -> "IN_TRANSIT".equals(before) ? "OUT_FOR_DELIVERY" : null;
            case "deliver" -> "OUT_FOR_DELIVERY".equals(before) ? "DELIVERED" : null;
            case "retry" -> "FAILED".equals(before) ? "IN_TRANSIT" : null;
            default -> null;
        };
        if (next == null) throw conflict("Không thể thực hiện thao tác ở trạng thái vận chuyển hiện tại.");
        return next;
    }

    @PreAuthorize("hasRole('CUSTOMER') and #actor == principal")
    public void receive(Long actor, Long id) {
        var group = locks.byParcel(id);
        group.customer(actor);
        var parcel = group.parcel(id);
        locks.checkOpen(parcel);
        if (parcel.getStatus() != DELIVERED || !locks.funds(parcel, locks.payment(group.order())).paid()) {
            throw conflict("Đơn hàng cần được giao thành công và xác nhận thanh toán.");
        }
        lifecycle.advance(parcel, COMPLETED, actor, "Khách hàng xác nhận đã nhận đủ hàng");
    }
}
