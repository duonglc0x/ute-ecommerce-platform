package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.*;
import com.ute.utecommerce.dto.Fulfilment.*;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.ute.utecommerce.service.OrderRules.missing;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderQueryService {
    private static final String SELLER = "hasRole('SELLER') and #actor == principal";
    private static final String CUSTOMER = "hasRole('CUSTOMER') and #actor == principal";
    private static final String MANAGER = "hasAnyRole('MANAGER','ADMIN')";
    private static final int SIZE = 12;
    private final EntityManager em;
    private final ParcelReader reader;
    private final SellerAccess access;
    private final ShippingProviderRepository providers;
    private final ShopOrderRepository parcels;
    private final ShipmentRepository shipments;
    private final ShipmentTrackingRepository tracking;

    @PreAuthorize(SELLER)
    public List<Carrier> providers(Long actor) {
        access.orderShop(actor);
        return providers.findByStatusOrderByNameAsc("ACTIVE").stream()
                .map(p -> new Carrier(p.getId(), p.getName(), p.getCode())).toList();
    }

    @PreAuthorize(SELLER)
    public Page<ParcelView> sellerOrders(Long actor, Filters filters) {
        return orders(new Search(Board.ORDERS, filters, access.orderShop(actor).getId(), null), true);
    }

    @PreAuthorize(SELLER)
    public ParcelView sellerOrder(Long actor, Long id) {
        Long shop = access.orderShop(actor).getId();
        return detail(parcels.findById(id).filter(p -> p.getShop().getId().equals(shop)).orElseThrow(OrderRules::missing));
    }

    @PreAuthorize(MANAGER)
    public Page<ParcelView> managerOrders(Filters filters) {
        return orders(new Search(Board.ORDERS, filters, filters.shopId(), null), false);
    }

    @PreAuthorize(MANAGER)
    public Page<ParcelView> shipments(Filters filters) {
        return orders(new Search(Board.SHIPMENTS, filters, filters.shopId(), null), true);
    }

    private Page<ParcelView> orders(Search search, boolean address) {
        var rows = search.rows("p", " join fetch p.order join fetch p.shop", ShopOrder.class);
        var items = reader.read(rows, false, false).stream().map(d -> d.view(address, false)).toList();
        return search.page(items);
    }

    @PreAuthorize(MANAGER)
    public ParcelView shipment(Long id) {
        return detail(shipments.findById(id).orElseThrow(OrderRules::missing).getShopOrder());
    }

    private ParcelView detail(ShopOrder p) {
        return reader.read(List.of(p), true, false).getFirst().view(true, true);
    }

    @PreAuthorize(MANAGER)
    public Summary order(Long id) {
        var order = em.find(Order.class, id);
        if (order == null) throw missing();
        var data = reader.read(parcels.findByOrder_IdOrderByIdAsc(id), true, false);
        var shops = data.stream().map(d -> d.view(true, true)).toList();
        var collected = "VIETQR".equals(order.getPaymentMethod()) && "SUCCESS".equals(order.getPaymentStatus())
                ? order.getTotalAmount() : data.stream().map(ParcelReader.Data::collected)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(id, order.getOrderCode(), order.getTotalAmount(),
                OrderRules.aggregate(shops.stream().map(ParcelView::status).toList()),
                order.getPaymentStatus(), collected, shops);
    }

    @PreAuthorize(CUSTOMER)
    public Delivery tracking(Long actor, Long id) {
        var shipment = shipments.findByShopOrder_Id(id)
                .filter(s -> s.getShopOrder().getOrder().getUser().getId().equals(actor))
                .orElseThrow(OrderRules::missing);
        var events = tracking.findByShipment_IdOrderByEventAtAscIdAsc(shipment.getId()).stream()
                .map(ParcelReader::tracking).toList();
        return ParcelReader.shipment(shipment, events);
    }

    @PreAuthorize(SELLER)
    public Page<Cancellation> sellerRequests(Long actor, Filters f) {
        return requests(new Search(Board.REQUESTS, f, access.orderShop(actor).getId(), null));
    }

    @PreAuthorize(MANAGER)
    public Page<Cancellation> managerRequests(Filters f) {
        return requests(new Search(Board.REQUESTS, f, f.shopId(), null));
    }

    @PreAuthorize(CUSTOMER)
    public Page<Cancellation> customerRequests(Long actor, Filters f) {
        return requests(new Search(Board.REQUESTS, f, null, actor));
    }

    private Page<Cancellation> requests(Search search) {
        var rows = search.rows("c", " join fetch c.requestedBy left join fetch c.reviewedBy", OrderCancelRequest.class);
        return search.page(rows.stream().map(ParcelReader::cancellation).toList());
    }

    private enum Board { ORDERS, SHIPMENTS, REQUESTS }

    // Only server-defined HQL fragments are combined. Filter values are always bound parameters.
    private class Search {
        private final Board board;
        private final String source;
        private final String key;
        private final String date;
        private final int page;
        private final Object status;
        private final StringBuilder where = new StringBuilder(" where 1=1");
        private final Map<String,Object> params = new HashMap<>();

        Search(Board board, Filters f, Long shop, Long customer) {
            this.board = board;
            source = switch (board) {
                case ORDERS -> " from ShopOrder p";
                case SHIPMENTS -> " from Shipment s join s.shopOrder p";
                case REQUESTS -> " from OrderCancelRequest c join c.shopOrder p";
            };
            key = switch (board) {
                case ORDERS -> "p";
                case SHIPMENTS -> "s";
                case REQUESTS -> "c";
            };
            date = board == Board.SHIPMENTS ? "s.shippedAt" : key + ".createdAt";
            page = Objects.requireNonNullElse(f.page(), 0);
            if (board == Board.SHIPMENTS && "COD_PENDING".equals(f.status())) {
                status = null;
                where.append(" and p.order.paymentMethod = 'COD' and p.order.paymentStatus = 'PENDING'")
                     .append(" and p.status = DELIVERED and not exists (select r.id from CodReceipt r where r.shopOrder = p)");
            } else {
                status = parseStatus(f.status());
            }
            if (shop != null) filter("p.shop.id = :shop", "shop", shop);
            if (customer != null) filter("p.order.user.id = :customer", "customer", customer);
            if (f.paymentMethod() != null) filter("p.order.paymentMethod = :method", "method", f.paymentMethod());
            if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
                throw new ResponseStatusException(BAD_REQUEST, "Khoảng ngày không hợp lệ.");
            }
            if (f.from() != null) filter(date + " >= :start", "start", f.from().atStartOfDay());
            if (f.to() != null) filter(date + " <= :end", "end", f.to().atTime(23,59,59,999999000));
            if (f.q() != null && !f.q().isBlank()) {
                String extra = board == Board.SHIPMENTS ? " or locate(lower(:q),lower(s.trackingNumber)) > 0" : "";
                filter("(locate(lower(:q),lower(p.shopOrderCode)) > 0 or locate(lower(:q),lower(p.order.orderCode)) > 0"
                        + " or locate(lower(:q),lower(p.shop.name)) > 0 or locate(lower(:q),lower(p.order.receiverName)) > 0"
                        + extra + ")", "q", f.q().strip());
            }
        }

        private Object parseStatus(String value) {
            if (value == null || value.isBlank()) return null;
            try {
                return switch (board) {
                    case ORDERS -> ShopOrderStatus.valueOf(value);
                    case REQUESTS -> OrderCancelRequestStatus.valueOf(value);
                    case SHIPMENTS -> {
                        if (!Set.of("IN_TRANSIT", "OUT_FOR_DELIVERY", "DELIVERED", "FAILED", "PENDING", "CANCELLED")
                                .contains(value)) throw new IllegalArgumentException();
                        yield value;
                    }
                };
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(BAD_REQUEST, "Trạng thái lọc không hợp lệ.");
            }
        }

        private void filter(String expression, String name, Object value) {
            where.append(" and ").append(expression);
            params.put(name, value);
        }

        private <T> TypedQuery<T> query(String hql, Class<T> type) {
            var query = em.createQuery(hql, type);
            params.forEach(query::setParameter);
            return query;
        }

        <T> List<T> rows(String projection, String fetch, Class<T> type) {
            String selected = status == null ? "" : " and " + key + ".status = :state";
            String rowSource = board == Board.REQUESTS
                    ? " from OrderCancelRequest c join fetch c.shopOrder p join fetch p.order join fetch p.shop"
                    : source;
            var query = query("select " + projection + rowSource + fetch + where + selected
                    + " order by " + date + " desc, " + key + ".id desc", type);
            if (status != null) query.setParameter("state", status);
            return query.setFirstResult(page * SIZE).setMaxResults(SIZE).getResultList();
        }

        <T> Page<T> page(List<T> items) {
            var stats = new LinkedHashMap<String,Long>();
            String column = key + ".status";
            var counts = query("select " + column + ", count(*)" + source + where
                    + " group by " + column, Object[].class);
            for (var row : counts.getResultList()) stats.put(row[0].toString(), (Long) row[1]);
            long total = stats.values().stream().mapToLong(Long::longValue).sum();
            stats.put("TOTAL", total);
            if (board == Board.ORDERS) {
                stats.put("PENDING_CANCELLATION", query("select count(*)" + source + where
                        + " and exists (select c.id from OrderCancelRequest c where c.shopOrder = p and c.status = PENDING)",
                        Long.class).getSingleResult());
            } else if (board == Board.SHIPMENTS) {
                var cash = query("select count(*), count(r.id)" + source
                        + " left join CodReceipt r on r.shopOrder = p" + where
                        + " and p.order.paymentMethod = 'COD' and p.status <> CANCELLED", Object[].class).getSingleResult();
                stats.put("COD_PENDING", (Long) cash[0] - (Long) cash[1]);
                stats.put("COD_COLLECTED", (Long) cash[1]);
            }
            long matched = status == null ? total : stats.getOrDefault(status.toString(), 0L);
            return new Page<>(items, (int) ((matched + SIZE - 1) / SIZE), matched, stats);
        }
    }
}
