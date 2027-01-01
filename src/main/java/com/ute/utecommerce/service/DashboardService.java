package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Chat.Side;
import com.ute.utecommerce.dto.Dashboard;
import com.ute.utecommerce.dto.Dashboard.Point;
import com.ute.utecommerce.repository.ChatQueries;
import com.ute.utecommerce.repository.DashboardClock;
import com.ute.utecommerce.repository.DashboardOperations;
import com.ute.utecommerce.repository.DashboardQueries;
import com.ute.utecommerce.repository.DashboardQueries.DailySales;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.ute.utecommerce.repository.DashboardQueries.Events.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {
    private static final DailySales EMPTY = new DailySales(BigDecimal.ZERO, BigDecimal.ZERO);
    private final DashboardQueries queries;
    private final DashboardOperations operations;
    private final SellerAccess access;
    private final ChatQueries chat;
    private final DashboardClock clock;

    @PreAuthorize("hasRole('ADMIN')")
    public Dashboard admin(LocalDate from, LocalDate to) {
        return financial(DashboardRange.of(from, to), null, operations.platform(false));
    }

    @PreAuthorize("hasRole('SELLER') and #actor == principal")
    public Dashboard seller(Long actor, LocalDate from, LocalDate to) {
        var range = DashboardRange.of(from, to);
        long shop = access.orderShop(actor).getId();
        var current = operations.seller(shop);
        queries.sellerRevenue(current, shop, LocalDate.now(DashboardRange.ZONE));
        current.put("unread", chat.unread(actor, Side.SELLER));
        return financial(range, shop, current);
    }

    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    public Dashboard manager(LocalDate from, LocalDate to) {
        var range = DashboardRange.of(from, to);
        var params = range.parameters(null, clock);
        var orders = queries.daily(ORDERS, params);
        var shops = queries.daily(SHOPS, params);
        var approvals = queries.daily(APPROVALS, params);
        var points = range.from().datesUntil(range.to().plusDays(1)).map(date ->
                new Point(date, orders.getOrDefault(date, 0L), null, null, null,
                        shops.getOrDefault(date, 0L), approvals.getOrDefault(date, 0L))).toList();
        return new Dashboard(range.from(), range.to(), operations.platform(true), Map.of(), Map.of(), points,
                queries.orders(params), queries.shipments(params), List.of(), List.of(), operations.platformTables(true));
    }

    private Dashboard financial(DashboardRange range, Long shop, Map<String, Number> current) {
        boolean admin = shop == null;
        var params = range.parameters(shop, clock);
        var earlier = range.previous().parameters(shop, clock);
        var statuses = queries.orders(params);
        var orders = queries.daily(ORDERS, params);
        var sales = queries.dailySales(params);
        var users = admin ? queries.daily(REGISTRATIONS, params) : Map.<LocalDate, Long>of();
        var points = range.from().datesUntil(range.to().plusDays(1)).map(date -> {
            var values = sales.getOrDefault(date, EMPTY);
            return new Point(date, orders.getOrDefault(date, 0L), values.sales(), values.sellerRevenue(),
                    admin ? users.getOrDefault(date, 0L) : null, null, null);
        }).toList();
        return new Dashboard(range.from(), range.to(), current, totals(params, statuses, admin),
                totals(earlier, queries.orders(earlier), admin), points, statuses, Map.of(),
                admin ? queries.topShops(params) : List.of(), queries.topProducts(params),
                admin ? operations.platformTables(false) : operations.sellerTables(shop));
    }

    private Map<String, Number> totals(Map<String, Object> params, Map<String, Long> statuses, boolean admin) {
        var totals = new LinkedHashMap<String, Number>();
        totals.put("orders", statuses.values().stream().mapToLong(Long::longValue).sum());
        totals.put("cancelled", statuses.getOrDefault("CANCELLED", 0L));
        var sales = queries.sales(params);
        totals.put("completed", sales.completed());
        totals.put("subtotal", sales.subtotal());
        totals.put("shopDiscount", sales.shopDiscount());
        totals.put("platformDiscount", sales.platformDiscount());
        totals.put("sales", sales.sales());
        totals.put("shipping", sales.shipping());
        totals.put("customerDue", sales.customerDue());
        totals.put("commission", sales.commission());
        totals.put("sellerRevenue", sales.sellerRevenue());
        if (admin) {
            totals.put("registrations", queries.registrations(params));
            totals.put("commissionAfterVoucher", sales.commission().subtract(sales.platformDiscount()));
            queries.receipts(totals, params);
        }
        return totals;
    }
}
