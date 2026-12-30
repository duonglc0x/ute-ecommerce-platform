package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import com.ute.utecommerce.dto.CustomerAccount.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class CustomerAccountService {
    private final UserRepository users;
    private final AddressRepository addresses;
    private final NotificationRepository notifications;
    private final OrderRepository orders;
    private final OrderStatusHistoryRepository events;
    private final CustomerAccountRepository account;
    private final ReviewRepository reviews;

    public List<AddressView> addresses(Long actor) {
        return addresses.findByUser_IdOrderByIsDefaultDescIdAsc(actor).stream().map(this::view).toList();
    }

    private AddressView view(Address a) {
        return new AddressView(a.getId(), a.getReceiverName(), a.getReceiverPhone(), a.getProvince(),
                a.getDistrict(), a.getWard(), a.getAddressDetail(), a.getIsDefault());
    }

    private Address owned(Long id, Long actor) {
        return addresses.findByIdAndUser_Id(id,actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    @Transactional
    public AddressView saveAddress(Long actor, Long id, AddressInput input) {
        // Serialize default selection per user, releasing MySQL's generated unique key before reassignment.
        var user = users.findLockedById(actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        Address row = id == null ? new Address() : owned(id,actor);
        var current = addresses.findByUser_IdAndIsDefaultTrue(actor);
        if (input.isDefault() && current.isPresent() && !current.get().getId().equals(id)) {
            current.get().setIsDefault(false);
            addresses.flush();
        }
        row.setUser(user);
        row.setReceiverName(input.receiverName().strip());
        row.setReceiverPhone(input.receiverPhone());
        row.setProvince(input.province().strip());
        row.setDistrict(input.district() == null ? null : input.district().strip());
        row.setWard(input.ward().strip());
        row.setAddressDetail(input.addressDetail().strip());
        row.setIsDefault(input.isDefault() || current.isEmpty() || row.getIsDefault());
        return view(addresses.save(row));
    }

    @Transactional
    public void deleteAddress(Long actor, Long id) {
        users.findLockedById(actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        Address row = owned(id,actor);
        addresses.delete(row);
        if (row.getIsDefault()) {
            addresses.flush();
            addresses.findByUser_IdOrderByIsDefaultDescIdAsc(actor).stream().findFirst().ifPresent(a -> a.setIsDefault(true));
        }
    }

    public Notices notices(Long actor, boolean unread, int page) {
        var request = PageRequest.of(page,10);
        var rows = unread ? notifications.findByUser_IdAndIsReadFalseOrderByCreatedAtDescIdDesc(actor,request)
                          : notifications.findByUser_IdOrderByCreatedAtDescIdDesc(actor,request);
        var items = rows.stream().map(n -> new Notice(n.getId(),n.getTitle(),n.getContent(),n.getType(),
                n.getTargetUrl(),n.getIsRead(),n.getCreatedAt())).toList();
        return new Notices(items,page,rows.getTotalPages(),notifications.countByUser_IdAndIsReadFalse(actor));
    }

    @Transactional
    public void read(Long actor, Long id) {
        if (id == null) {
            account.markRead(actor,TokenService.now());
            return;
        }
        var row = notifications.findByIdAndUser_Id(id,actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if (!row.getIsRead()) {
            row.setIsRead(true);
            row.setReadAt(TokenService.now());
        }
    }

    public History history(Long actor, ShopOrderStatus status, String query, int page) {
        var rows = account.purchases(actor,status,query.strip(),PageRequest.of(page,8));
        return new History(purchases(rows.getContent(),false),page,rows.getTotalPages());
    }

    public Purchase detail(Long actor, Long id) {
        var row = orders.findByIdAndUser_Id(id,actor).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        return purchases(List.of(row),true).getFirst();
    }

    // Batch only IDs from the customer's own orders. Use immutable line snapshots, including discontinued products.
    private List<Purchase> purchases(List<Order> rows, boolean detail) {
        if (rows.isEmpty()) return List.of();
        var parcels = account.parcels(rows.stream().map(Order::getId).toList());
        var ids = parcels.stream().map(ShopOrder::getId).toList();
        Map<Long,Long> reviewIds = ids.isEmpty() ? Map.of() : reviews.linksForParcels(ids).stream()
                .collect(Collectors.toMap(ReviewRepository.Link::getItemId, ReviewRepository.Link::getReviewId));
        Map<Long,List<Line>> lines = new HashMap<>();
        for (var item : account.lines(ids)) {
            var parcel = item.getShopOrder();
            var state = ReviewService.eligibility(parcel.getStatus(), reviewIds.get(item.getId()));
            lines.computeIfAbsent(parcel.getId(), key -> new ArrayList<>()).add(new Line(
                    item.getProductName(), item.getVariantName(), item.getSku(), item.getImageUrl(),
                    item.getUnitPrice(), item.getQuantity(), item.getTotalPrice(), item.getId(),
                    state.canReview(), state.reviewed(), state.reviewId()));
        }
        Map<Long,Shipment> shipping = new HashMap<>();
        Map<Long,List<StatusEvent>> timeline = new HashMap<>();
        if (detail && !ids.isEmpty()) {
            for (var event : events.findByShopOrder_IdInOrderByCreatedAtAscIdAsc(ids)) {
                timeline.computeIfAbsent(event.getShopOrder().getId(), k -> new ArrayList<>())
                        .add(new StatusEvent(event.getOldStatus(), event.getNewStatus(), event.getNote(), event.getCreatedAt()));
            }
        }
        if (detail) account.shipments(ids).forEach(s -> shipping.put(s.getShopOrder().getId(),s));
        Map<Long,List<Parcel>> byOrder = new HashMap<>();
        for (var s : parcels) {
            Shipment tracking = shipping.get(s.getId());
            var parcel = new Parcel(s.getShop().getName(),s.getShopOrderCode(),s.getStatus(),
                    tracking == null ? null : tracking.getProvider().getName(),
                    tracking == null ? null : tracking.getTrackingNumber(),lines.getOrDefault(s.getId(),List.of()),
                    s.getShop().getId(), s.getSubtotal(), s.getShippingFee(), s.getShopDiscount().add(s.getPlatformDiscount()),
                    s.getTotalAmount(), s.getNote(), timeline.getOrDefault(s.getId(), List.of()));
            byOrder.computeIfAbsent(s.getOrder().getId(), key -> new ArrayList<>()).add(parcel);
        }
        return rows.stream().map(o -> new Purchase(o.getId(),o.getOrderCode(),o.getCreatedAt(),o.getPaymentMethod(),
                o.getPaymentStatus(),o.getTotalAmount(),o.getSubtotal(),o.getShippingFee(),o.getDiscountAmount(),
                detail ? new AddressView(null,o.getReceiverName(),o.getReceiverPhone(),o.getProvince(),o.getDistrict(),
                        o.getWard(),o.getAddressDetail(),false) : null,byOrder.getOrDefault(o.getId(), List.of()))).toList();
    }
}
