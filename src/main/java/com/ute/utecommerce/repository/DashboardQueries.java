package com.ute.utecommerce.repository;

import com.ute.utecommerce.dto.Dashboard.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DashboardQueries {
    private final NamedParameterJdbcTemplate db;
    private final DashboardClock clock;
    // One transition per parcel. Duplicate imports of the history must not multiply the money or item counts.
    private static final String COMPLETED = """
            from shop_orders o join order_status_history h on h.shop_order_id=o.id
            where o.status='COMPLETED' and h.new_status='COMPLETED'
              and h.id=(select min(x.id) from order_status_history x
                        where x.shop_order_id=o.id and x.new_status='COMPLETED')
            """;
    private static final String IN_PERIOD = " and h.created_at>=:start and h.created_at<:end ";
    private static final String SCOPED = " and o.shop_id=:shop ";

    private static String scope(Map<String, Object> params) {
        return params.containsKey("shop") ? SCOPED : "";
    }

    public record Sales(long completed, BigDecimal subtotal, BigDecimal shopDiscount, BigDecimal platformDiscount,
                        BigDecimal shipping, BigDecimal customerDue, BigDecimal commission, BigDecimal sellerRevenue) {
        public BigDecimal sales() {
            return subtotal.subtract(shopDiscount).subtract(platformDiscount);
        }
    }

    public Sales sales(Map<String, Object> params) {
        return db.queryForObject("""
                select count(*), coalesce(sum(o.subtotal),0), coalesce(sum(o.shop_discount),0),
                       coalesce(sum(o.platform_discount),0), coalesce(sum(o.shipping_fee),0),
                       coalesce(sum(o.total_amount),0), coalesce(sum(o.commission_amount),0),
                       coalesce(sum(o.seller_revenue),0)
                """ + COMPLETED + IN_PERIOD + scope(params), params, (rs, i) -> new Sales(rs.getLong(1),
                rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5),
                rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8)));
    }

    public void sellerRevenue(Map<String, Number> current, long shop, LocalDate today) {
        var params = Map.of("shop", shop, "today", clock.midnight(today), "tomorrow", clock.midnight(today.plusDays(1)),
                "month", clock.midnight(today.withDayOfMonth(1)));
        db.query("""
                select coalesce(sum(o.seller_revenue),0),
                       coalesce(sum(case when h.created_at>=:today then o.seller_revenue else 0 end),0),
                       coalesce(sum(case when h.created_at>=:month then o.seller_revenue else 0 end),0)
                """ + COMPLETED + SCOPED + " and h.created_at<:tomorrow", params, rs -> {
            current.put("totalRevenue", rs.getBigDecimal(1));
            current.put("todayRevenue", rs.getBigDecimal(2));
            current.put("monthRevenue", rs.getBigDecimal(3));
        });
    }

    public void receipts(Map<String, Number> totals, Map<String, Object> params) {
        // A completed COD payment summarizes its receipts. Only the latter are cash movements.
        BigDecimal cod = db.queryForObject("""
                select coalesce(sum(c.amount),0) from cod_receipts c
                join payments p on p.id=c.payment_id join shop_orders o on o.id=c.shop_order_id
                join orders b on b.id=p.order_id and b.id=o.order_id
                where p.method='COD' and b.payment_method='COD' and c.amount=o.total_amount
                  and p.status in ('PENDING','SUCCESS','PARTIALLY_REFUNDED','REFUNDED')
                  and c.collected_at>=:startUtc and c.collected_at<:endUtc
                """, params, BigDecimal.class);
        BigDecimal qr = db.queryForObject("""
                select coalesce(sum(p.amount),0) from payments p join orders b on b.id=p.order_id
                where p.method='VIETQR' and b.payment_method='VIETQR'
                  and p.status in ('SUCCESS','PARTIALLY_REFUNDED','REFUNDED')
                  and p.paid_at>=:startUtc and p.paid_at<:endUtc
                """, params, BigDecimal.class);
        BigDecimal refunds = db.queryForObject("""
                select coalesce(sum(r.amount),0) from refunds r
                where r.status in ('SUCCESS','REFUNDED','COMPLETED')
                  and r.refunded_at>=:startUtc and r.refunded_at<:endUtc
                """, params, BigDecimal.class);
        totals.put("cod", cod);
        totals.put("vietqr", qr);
        totals.put("collected", qr.add(cod));
        totals.put("refunded", refunds);
        totals.put("netCollected", qr.add(cod).subtract(refunds));
    }

    public Map<String, Long> orders(Map<String, Object> params) {
        return counts("""
                select o.status, count(*) from shop_orders o where o.created_at>=:start and o.created_at<:end
                """ + scope(params) + " group by o.status", params);
    }

    public Map<String, Long> shipments(Map<String, Object> params) {
        return counts("""
                select status, count(*) from shipments where shipped_at>=:start and shipped_at<:end group by status
                """, params);
    }

    private Map<String, Long> counts(String query, Map<String, Object> params) {
        var result = new TreeMap<String, Long>();
        db.query(query, params, rs -> { result.put(rs.getString(1), rs.getLong(2)); });
        return result;
    }

    public enum Events {
        ORDERS("shop_orders o"), REGISTRATIONS("users o"), SHOPS("shops o"),
        APPROVALS("audit_logs o", " and o.action='PRODUCT_APPROVED' ");

        private final String source;
        private final String filter;
        Events(String source) { this(source, ""); }
        Events(String source, String filter) {
            this.source = source;
            this.filter = filter;
        }
    }

    public Map<LocalDate, Long> daily(Events event, Map<String, Object> params) {
        var result = new TreeMap<LocalDate, Long>();
        String day = clock.day("o.created_at");
        String query = "select " + day + ", count(*) from " + event.source
                + " where o.created_at>=:start and o.created_at<:end " + event.filter + scope(params)
                + " group by " + day;
        db.query(query, params, rs -> { result.put(rs.getObject(1, LocalDate.class), rs.getLong(2)); });
        return result;
    }

    public record DailySales(BigDecimal sales, BigDecimal sellerRevenue) {}

    public Map<LocalDate, DailySales> dailySales(Map<String, Object> params) {
        var result = new TreeMap<LocalDate, DailySales>();
        db.query("""
                select %s, sum(o.subtotal-o.shop_discount-o.platform_discount),
                       sum(o.seller_revenue)
                """.formatted(clock.day("h.created_at")) + COMPLETED + IN_PERIOD + scope(params)
                + " group by " + clock.day("h.created_at"), params, rs -> {
            result.put(rs.getObject(1, LocalDate.class), new DailySales(rs.getBigDecimal(2), rs.getBigDecimal(3)));
        });
        return result;
    }

    public long registrations(Map<String, Object> params) {
        return db.queryForObject("select count(*) from users where created_at>=:start and created_at<:end",
                params, Long.class);
    }

    public List<Ranking> topProducts(Map<String, Object> params) {
        return ranking("""
                select v.product_id, max(i.product_name), sum(i.quantity), sum(i.total_price)
                from order_items i join product_variants v on v.id=i.variant_id
                join (
                """ + "select o.id " + COMPLETED + IN_PERIOD + scope(params) + """
                ) sold on sold.id=i.shop_order_id
                group by v.product_id order by sum(i.quantity) desc, v.product_id limit 5
                """, params);
    }

    public List<Ranking> topShops(Map<String, Object> params) {
        return ranking("""
                select s.id, s.name, count(*), sum(sold.subtotal-sold.shop_discount-sold.platform_discount)
                from shops s join (
                """ + "select o.shop_id,o.subtotal,o.shop_discount,o.platform_discount " + COMPLETED + IN_PERIOD + """
                ) sold on sold.shop_id=s.id
                group by s.id,s.name order by sum(sold.subtotal-sold.shop_discount-sold.platform_discount) desc,
                s.id limit 5
                """, params);
    }

    private List<Ranking> ranking(String sql, Map<String, Object> params) {
        return db.query(sql, params, (rs, i) -> new Ranking(rs.getLong(1), rs.getString(2), rs.getLong(3),
                rs.getBigDecimal(4)));
    }
}
