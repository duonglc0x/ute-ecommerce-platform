package com.ute.utecommerce;

import java.time.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:stats;MODE=MySQL;NON_KEYWORDS=VALUE,KEY",
        "spring.jpa.properties.hibernate.jdbc.time_zone=UTC"
})
class DashboardApiTests extends WorkflowFixture {
    private static final String ADMIN_STATS = "/api/admin/console/dashboard";
    private static final String MANAGER_STATS = MANAGER + "/dashboard/statistics";
    private static final String SELLER_STATS = SELLER + "/dashboard";
    private static final String FEB = "?from=2024-02-01&to=2024-02-29";

    @Test
    void emptySeriesIncludesLeapDayAndRejectsInvalidRangesAndWrongRoles() throws Exception {
        fetch(admin, ADMIN_STATS + "?from=2001-01-01&to=2001-01-01").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.orders").value(0))
                .andExpect(jsonPath("$.period.sellerRevenue").value(0))
                .andExpect(jsonPath("$.series[0].sales").value(0))
                .andExpect(jsonPath("$.topProducts").isEmpty());
        fetch(manager, MANAGER_STATS + FEB).andExpect(status().isOk())
                .andExpect(jsonPath("$.series.length()").value(29))
                .andExpect(jsonPath("$.series[28].date").value("2024-02-29"))
                .andExpect(jsonPath("$.series[0].sales").doesNotExist())
                .andExpect(jsonPath("$.current.commission").doesNotExist())
                .andExpect(jsonPath("$.period").isEmpty());
        fetch(manager, ADMIN_STATS).andExpect(status().isForbidden());
        fetch(sellerA, ADMIN_STATS).andExpect(status().isForbidden());
        fetch(buyer, SELLER_STATS).andExpect(status().isForbidden());
        fetch(admin, ADMIN_STATS + "?from=2024-01-02&to=2024-01-01").andExpect(status().isBadRequest());
        fetch(sellerA, SELLER_STATS + "?from=2024-01-01&to=2025-01-01").andExpect(status().isBadRequest());
    }

    @Test
    void partialCashThenCancellationAndCompletionUseDistinctAmountsAndTheActualCompletionDay() throws Exception {
        sql.update("""
                insert into commission_configs(shop_id,rate,effective_from,created_at)
                values(?,10,'2020-01-01','2020-01-01')
                """, variantA.getProduct().getShop().getId());
        place("COD");
        deliver(a);
        fetch(manager, MANAGER_STATS).andExpect(status().isOk())
                .andExpect(jsonPath("$.current.pendingCod").isNumber())
                .andExpect(jsonPath("$.shipments.DELIVERED").isNumber());
        done(manager, cod(a), a.cash());
        assertPayment("PENDING",492000,192000);
        sql.update("update cod_receipts set collected_at='2024-01-31 17:00:00' where shop_order_id=?", a.id());
        fetch(admin, ADMIN_STATS + FEB).andExpect(status().isOk())
                .andExpect(jsonPath("$.period.cod").value(192000))
                .andExpect(jsonPath("$.period.sales").value(0));
        done(buyer, b.customerUrl() + "/cancel", REASON);
        done(buyer, a.customerUrl() + "/confirm-receipt", Map.of());
        sql.update("update shop_orders set created_at='2024-01-31 16:59:59.999999' where order_id=?", order.orderId());
        sql.update("""
                update order_status_history set created_at='2024-02-29 16:59:59.999999'
                where shop_order_id=? and new_status='COMPLETED'
                """, a.id());
        sql.update("""
                insert into order_status_history(shop_order_id,new_status,created_at)
                values(?,'COMPLETED','2024-02-29 17:00:00')
                """, a.id());
        sql.update("update product_variants set price=1 where id=?", a.variantId());
        fetch(admin, ADMIN_STATS + FEB).andExpect(status().isOk())
                .andExpect(jsonPath("$.previous.orders").value(2))
                .andExpect(jsonPath("$.previous.cancelled").value(1))
                .andExpect(jsonPath("$.period.orders").value(0))
                .andExpect(jsonPath("$.period.completed").value(1))
                .andExpect(jsonPath("$.period.subtotal").value(200000))
                .andExpect(jsonPath("$.period.shopDiscount").value(20000))
                .andExpect(jsonPath("$.period.platformDiscount").value(18000))
                .andExpect(jsonPath("$.period.sales").value(162000))
                .andExpect(jsonPath("$.series[28].sales").value(162000))
                .andExpect(jsonPath("$.period.shipping").value(30000))
                .andExpect(jsonPath("$.period.customerDue").value(192000))
                .andExpect(jsonPath("$.period.collected").value(192000))
                .andExpect(jsonPath("$.period.commission").value(18000))
                .andExpect(jsonPath("$.period.commissionAfterVoucher").value(0))
                .andExpect(jsonPath("$.period.sellerRevenue").value(162000))
                .andExpect(jsonPath("$.topProducts[0].units").value(2))
                .andExpect(jsonPath("$.topProducts[0].total").value(200000))
                .andExpect(jsonPath("$.topShops[0].id").value(a.shopId()));
        fetch(admin, ADMIN_STATS + "?from=2024-03-01&to=2024-03-01").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.completed").value(0));
        fetch(sellerA, SELLER_STATS + FEB + "&shopId=" + b.shopId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.current.orders").value(1))
                .andExpect(jsonPath("$.current.lowStock").value(1))
                .andExpect(jsonPath("$.current.totalRevenue").value(162000))
                .andExpect(jsonPath("$.period.sellerRevenue").value(162000))
                .andExpect(jsonPath("$.period.collected").doesNotExist())
                .andExpect(jsonPath("$.tables.recentOrders[0].id").value(a.id()));
        fetch(sellerB, SELLER_STATS + FEB + "&shopId=" + a.shopId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.current.cancelled").value(1))
                .andExpect(jsonPath("$.period.sellerRevenue").value(0))
                .andExpect(jsonPath("$.topProducts").isEmpty())
                .andExpect(jsonPath("$.tables.recentOrders[0].id").value(b.id()));
    }

    private void assertStoredUtc(String lookup, long id) {
        var recorded = sql.queryForObject(lookup, LocalDateTime.class, id);
        assertThat(recorded).isBetween(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(2),
                LocalDateTime.now(ZoneOffset.UTC).plusSeconds(1));
    }

    private int waitingForCod() throws Exception {
        var response = fetch(manager, MANAGER_STATS).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(response).at("/current/pendingCod").asInt();
    }

    @Test
    void codQueueContainsOnlyDeliveredParcelsWithoutReceiptEvenForPartiallyPaidOrders() throws Exception {
        int before = waitingForCod();
        place("COD");
        assertThat(waitingForCod()).isEqualTo(before);
        deliver(a);
        deliver(b);
        assertThat(waitingForCod()).isEqualTo(before + 2);
        done(manager, cod(a), a.cash());
        assertPayment("PENDING",492000,192000);
        assertThat(waitingForCod()).isEqualTo(before + 1);
        done(manager, cod(b), b.cash());
        assertPayment("SUCCESS",492000,492000);
        assertStoredUtc("select collected_at from cod_receipts where shop_order_id=?", b.id());
        assertStoredUtc("select created_at from shop_orders where id=?", b.id());
        assertThat(waitingForCod()).isEqualTo(before);
        done(buyer, a.customerUrl() + "/confirm-receipt", Map.of());
        done(buyer, b.customerUrl() + "/confirm-receipt", Map.of());

        sql.update("update shop_orders set created_at='2024-06-30 17:00:00' where order_id=?", order.orderId());
        sql.update("""
                update order_status_history set created_at='2024-06-30 17:00:00'
                where shop_order_id in (?,?) and new_status='COMPLETED'
                """, a.id(), b.id());
        sql.update("update payments set paid_at='2024-06-30 17:00:00' where order_id=?", order.orderId());
        sql.update("update cod_receipts set collected_at='2024-06-30 17:00:00' where shop_order_id in (?,?)",
                a.id(), b.id());
        fetch(admin, ADMIN_STATS + "?from=2024-07-01&to=2024-07-01").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.orders").value(2))
                .andExpect(jsonPath("$.period.completed").value(2))
                .andExpect(jsonPath("$.period.sales").value(432000))
                .andExpect(jsonPath("$.period.collected").value(492000))
                .andExpect(jsonPath("$.topShops.length()").value(2))
                .andExpect(jsonPath("$.topProducts.length()").value(2));
    }

    @Test
    void transferIsCollectedBeforeCompletionAndOnlySuccessfulRefundCountsOnce() throws Exception {
        place("VIETQR");
        assertThat(callback()).isEqualTo(200);
        assertThat(callback()).isEqualTo(200);
        assertStoredUtc("select paid_at from payments where order_id=?", order.orderId());
        sql.update("update payments set paid_at='2024-04-30 16:59:59.999999' where order_id=?", order.orderId());
        String april = ADMIN_STATS + "?from=2024-04-01&to=2024-04-30";
        fetch(admin, april).andExpect(status().isOk())
                .andExpect(jsonPath("$.period.vietqr").value(492000))
                .andExpect(jsonPath("$.period.sales").value(0));
        done(buyer, a.customerUrl() + "/cancel", REASON);
        fetch(admin, april).andExpect(jsonPath("$.period.refunded").value(0));
        sql.update("update payments set status='PARTIALLY_REFUNDED' where order_id=?", order.orderId());
        sql.update("update refunds set status='SUCCESS', refunded_at='2024-04-30 17:00:00' where shop_order_id=?", a.id());
        fetch(admin, april).andExpect(status().isOk())
                .andExpect(jsonPath("$.period.netCollected").value(492000));
        fetch(admin, ADMIN_STATS + "?from=2024-05-01&to=2024-05-01").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.collected").value(0))
                .andExpect(jsonPath("$.period.refunded").value(192000))
                .andExpect(jsonPath("$.period.netCollected").value(-192000))
                .andExpect(jsonPath("$.period.sales").value(0));
    }
}
