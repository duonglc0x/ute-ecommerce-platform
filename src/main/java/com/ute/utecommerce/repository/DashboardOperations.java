package com.ute.utecommerce.repository;

import com.ute.utecommerce.dto.Dashboard.Row;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DashboardOperations {
    private final NamedParameterJdbcTemplate db;
    private final DashboardClock clock;
    private static final String PENDING_PRODUCTS = """
            from products p join shops s on s.id=p.shop_id
            where p.deleted_at is null and p.status='ACTIVE' and p.approval_status='PENDING'
            """;
    private static final String CANCELLATIONS = """
            from order_cancel_requests c join shop_orders o on o.id=c.shop_order_id where c.status='PENDING'
            """;
    private static final String PENDING_COD = """
            from shop_orders o join orders b on b.id=o.order_id
            where b.payment_method='COD' and b.payment_status='PENDING' and o.status='DELIVERED'
              and not exists (select 1 from cod_receipts r where r.shop_order_id=o.id)
            """;
    private static final String VISIBLE_REVIEWS = """
            from reviews r join order_items i on i.id=r.order_item_id join shop_orders o on o.id=i.shop_order_id
            where o.shop_id=:shop and r.status='VISIBLE'
            """;
    // Count sellable inventory per product, not one alert per variant.
    private static final String STOCK = """
            from (
                select p.id,p.name,p.updated_at,coalesce(sum(v.stock_quantity-v.reserved_quantity),0) as available
                from products p join shops s on s.id=p.shop_id
                left join product_variants v on v.product_id=p.id and v.status='ACTIVE'
                where p.shop_id=:shop and p.deleted_at is null and p.status='ACTIVE'
                  and p.approval_status='APPROVED' and s.status='ACTIVE'
                group by p.id,p.name,p.updated_at
            ) stock
            """;

    private long count(String source) {
        return db.queryForObject("select count(*) " + source, Map.of(), Long.class);
    }

    public Map<String, Number> platform(boolean manager) {
        Map<String, Number> stats = new LinkedHashMap<>();
        stats.put("shops", count("from shops"));
        stats.put("pendingShops", count("from shops where status='PENDING'"));
        stats.put("pendingProducts", count(PENDING_PRODUCTS));
        if (manager) {
            stats.put("suspendedShops", count("from shops where status='SUSPENDED'"));
            stats.put("visibleReviews", count("from reviews where status='VISIBLE'"));
            stats.put("hiddenReviews", count("from reviews where status='HIDDEN'"));
            stats.put("pending", count("from shop_orders where status='PENDING'"));
            stats.put("shipping", count("from shop_orders where status='SHIPPING'"));
            stats.put("failed", count("from shipments where status='FAILED'"));
            stats.put("delivered", count("from shipments where status='DELIVERED'"));
            stats.put("pendingCancellations", count(CANCELLATIONS));
            stats.put("pendingCod", count(PENDING_COD));
        } else {
            stats.put("users", count("from users"));
            stats.put("customers", count("from user_roles g join roles r on g.role_id=r.id where r.name='CUSTOMER'"));
            stats.put("activeShops", count("from shops where status='ACTIVE'"));
            stats.put("products", count("from products where deleted_at is null"));
        }
        return stats;
    }

    public Map<String, Number> seller(long shop) {
        Map<String, Number> stats = new LinkedHashMap<>();
        var params = Map.of("shop", shop);
        db.query("""
                select count(*),count(case when status='PENDING' then 1 end),
                       count(case when status in ('CONFIRMED','PROCESSING') then 1 end),
                       count(case when status='SHIPPING' then 1 end), count(case when status='COMPLETED' then 1 end),
                       count(case when status='CANCELLED' then 1 end) from shop_orders where shop_id=:shop
                """, params, rs -> {
            stats.put("orders", rs.getLong(1));
            stats.put("pending", rs.getLong(2));
            stats.put("processing", rs.getLong(3));
            stats.put("shipping", rs.getLong(4));
            stats.put("completed", rs.getLong(5));
            stats.put("cancelled", rs.getLong(6));
        });
        stats.put("pendingCancellations", db.queryForObject("select count(*) " + CANCELLATIONS +
                " and o.shop_id=:shop", params, Long.class));
        stats.put("products", db.queryForObject(
                "select count(*) from products where shop_id=:shop and deleted_at is null", params, Long.class));
        db.query("""
                select count(*), count(case when available between 1 and 5 then 1 end),
                       count(case when available<=0 then 1 end)
                """ + STOCK, params, rs -> {
            stats.put("activeProducts", rs.getLong(1));
            stats.put("lowStock", rs.getLong(2));
            stats.put("outOfStock", rs.getLong(3));
        });
        db.query("select count(*),coalesce(avg(r.rating),0) " + VISIBLE_REVIEWS, params, rs -> {
            stats.put("reviews", rs.getLong(1));
            stats.put("rating", rs.getBigDecimal(2));
        });
        return stats;
    }

    private List<Row> rows(String sql, Map<String, ?> params) {
        return db.query(sql + " limit 5", params, (rs, i) -> new Row(rs.getLong(1), rs.getString(2),
                rs.getString(3), rs.getString(4), clock.local(rs.getObject(5, LocalDateTime.class))));
    }

    private List<Row> recentOrders(Long shop) {
        return rows("select " + (shop == null ? "o.order_id" : "o.id") + """
                ,o.shop_order_code,s.name,o.status,o.created_at from shop_orders o join shops s on s.id=o.shop_id
                """ + (shop == null ? "" : " where o.shop_id=:shop ") + " order by o.created_at desc,o.id desc",
                shop == null ? Map.of() : Map.of("shop", shop));
    }

    public Map<String, List<Row>> sellerTables(long shop) {
        var params = Map.of("shop", shop);
        return Map.of("recentOrders", recentOrders(shop),
                "lowStock", rows("select id,name,available,'LOW',updated_at " + STOCK +
                        " where available between 1 and 5 order by available,id", params),
                "unanswered", rows("select r.id,i.product_name,r.comment,r.rating,r.created_at " + VISIBLE_REVIEWS +
                        " and r.seller_reply is null order by r.created_at desc,r.id desc", params));
    }

    public Map<String, List<Row>> platformTables(boolean manager) {
        var tables = new LinkedHashMap<String, List<Row>>();
        tables.put("pendingProducts", rows("select p.id,p.name,s.name,p.approval_status,p.updated_at " +
                PENDING_PRODUCTS + " order by p.updated_at desc,p.id desc", Map.of()));
        tables.put(manager ? "pendingShops" : "newShops", rows("""
                select s.id,s.name,u.full_name,s.status,s.created_at from shops s join users u on u.id=s.owner_id
                """ + (manager ? " where s.status='PENDING' " : "") + " order by s.created_at desc,s.id desc", Map.of()));
        if (manager) {
            tables.put("pendingCancellations", rows("select c.id,o.shop_order_code,c.reason,c.status,c.created_at " +
                    CANCELLATIONS + " order by c.created_at,c.id", Map.of()));
            tables.put("failed", rows("""
                    select s.id,o.shop_order_code,s.tracking_number,s.status,s.updated_at
                    from shipments s join shop_orders o on s.shop_order_id=o.id
                    where s.status='FAILED' order by s.updated_at desc,s.id desc
                    """, Map.of()));
            tables.put("pendingCod", rows("select o.id,o.shop_order_code,b.order_code,o.status,o.updated_at " +
                    PENDING_COD + " order by o.updated_at,o.id", Map.of()));
        } else {
            tables.put("recentOrders", recentOrders(null));
            tables.put("audit", rows("""
                    select a.id,a.action,coalesce(u.full_name,'Hệ thống'),a.entity_type,a.created_at
                    from audit_logs a left join users u on u.id=a.user_id order by a.created_at desc,a.id desc
                    """, Map.of()));
        }
        return tables;
    }
}
