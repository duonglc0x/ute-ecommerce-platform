package com.ute.utecommerce;

import com.ute.utecommerce.service.OperationNotifications.OrderNotice;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@RecordApplicationEvents
class OrderWorkflowApiTests extends WorkflowFixture {
    @Autowired ApplicationEvents events;

    @Test
    void eventsArePublishedOnlyAfterCommitAndOnceForTheRightRecipient() throws Exception {
        place("COD");
        events.clear();
        tx.executeWithoutResult(status -> {
            try {
                done(sellerA, a.sellerUrl() + "/confirm", Map.of());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
            assertThat(events.stream(OrderNotice.class)).isEmpty();
            status.setRollbackOnly();
        });
        assertThat(events.stream(OrderNotice.class)).isEmpty();
        assertThat(state(a)).isEqualTo("PENDING");
        done(sellerA, a.sellerUrl() + "/confirm", Map.of());
        send(sellerA, a.sellerUrl() + "/confirm", Map.of()).andExpect(status().isConflict());
        assertThat(events.stream(OrderNotice.class)).singleElement().satisfies(event -> {
            assertThat(event.recipientId()).isEqualTo(buyer.getId());
            assertThat(event.shopOrderId()).isEqualTo(a.id());
            assertThat(event.action()).isEqualTo("ORDER_CONFIRMED");
        });
    }

    @Test
    void combinedRolesCannotDeliverOrCollectForTheirOwnPurchaseOrShop() throws Exception {
        place("COD");
        for (var user : java.util.List.of(buyer, sellerA)) {
            sql.update("insert into user_roles(user_id,role_id,assigned_at) select ?,id,current_timestamp from roles where name='MANAGER'",
                    user.getId());
        }
        String shipment = ship(a);
        done(manager, shipment + "/out-for-delivery", Map.of());
        for (var user : java.util.List.of(buyer, sellerA)) {
            fetch(user, shipment).andExpect(status().isOk()).andExpect(jsonPath("$.canUpdateShipment").value(false));
            send(user, shipment + "/deliver", Map.of()).andExpect(status().isForbidden());
        }
        done(manager, shipment + "/deliver", Map.of());
        for (var user : java.util.List.of(buyer, sellerA)) {
            fetch(user, shipment).andExpect(jsonPath("$.canCollectCod").value(false));
            send(user, cod(a), a.cash()).andExpect(status().isForbidden());
        }
        done(manager, cod(a), a.cash());
        done(sellerB, b.sellerUrl() + "/confirm", Map.of());
        done(buyer, b.customerUrl() + "/cancel-request", REASON);
        long id = number("select id from order_cancel_requests where shop_order_id=?", b.id());
        fetch(buyer, MANAGER + "/cancellations?q=" + order.orderCode())
                .andExpect(jsonPath("$.items[0].canDecide").value(false));
        send(buyer, MANAGER + "/cancellations/" + id + "/approve", RESPONSE).andExpect(status().isForbidden());
        done(manager, MANAGER + "/cancellations/" + id + "/approve", RESPONSE);
        assertPayment("SUCCESS", 192000, 192000);
    }

    @Test
    void authenticatedReadersAreScopedByShopOrBuyerAndCanSearchSnapshots() throws Exception {
        place("COD");
        mvc.perform(get(SELLER + "/orders")).andExpect(status().isUnauthorized());
        fetch(buyer, SELLER + "/orders").andExpect(status().isForbidden());
        fetch(sellerB, MANAGER + "/orders").andExpect(status().isForbidden());
        fetch(other, customerOrder()).andExpect(status().isNotFound());
        send(other, a.customerUrl() + "/cancel", REASON).andExpect(status().isNotFound());
        fetch(sellerB, a.sellerUrl()).andExpect(status().isNotFound());
        send(sellerB, a.sellerUrl() + "/confirm", Map.of()).andExpect(status().isNotFound());
        fetch(sellerA, SELLER + "/orders?q=Minh&status=PENDING&paymentMethod=COD")
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(a.id()));
        fetch(sellerA, SELLER + "/orders?q=" + order.orderCode() + "&page=1")
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        fetch(sellerA, SELLER + "/shipping-providers").andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + providerId + ")]").isNotEmpty());
        var detail = fetch(sellerA, a.sellerUrl()).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(order.orderId()))
                .andExpect(jsonPath("$.totalAmount").value(a.amount())).andReturn().getResponse();
        assertThat(detail.getContentAsString()).contains(variantA.getSku())
                .doesNotContain(variantB.getSku(), order.paymentCode());
        fetch(manager, MANAGER + "/orders?q=" + order.orderCode() + "&shopId=" + b.shopId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(b.id()));
        fetch(admin, MANAGER + "/orders/" + order.orderId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.shops.length()").value(2));
        send(sellerA, a.sellerUrl() + "/prepare", Map.of()).andExpect(status().isConflict());
        send(sellerA, a.sellerUrl() + "/ship", handoff()).andExpect(status().isConflict());
        send(buyer, a.customerUrl() + "/confirm-receipt", Map.of()).andExpect(status().isConflict());
        assertThat(state(a)).isEqualTo("PENDING");
        assertStock(a, 3, 1);
    }

    @Test
    void filtersStatisticsAndHistoryStayWithinTheAuthorizedScope() throws Exception {
        place("COD");
        String filter = "?q=" + order.orderCode() + "&from=2000-01-01&to=2099-12-31";
        fetch(sellerA, SELLER + "/orders" + filter + "&shopId=" + b.shopId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.stats.TOTAL").value(1))
                .andExpect(jsonPath("$.items[0].shopId").value(a.shopId()));
        fetch(manager, MANAGER + "/orders" + filter + "&paymentMethod=VIETQR")
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        fetch(manager, MANAGER + "/orders?from=2030-01-01&to=2020-01-01").andExpect(status().isBadRequest());
        fetch(manager, MANAGER + "/orders?status=UNKNOWN").andExpect(status().isBadRequest());
        fetch(sellerA, SELLER + "/orders?page=-1").andExpect(status().isBadRequest());
        done(sellerA, a.sellerUrl() + "/confirm", Map.of());
        fetch(buyer, CUSTOMER + "/orders?status=PROCESSING").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].orderCode").value(order.orderCode()));
        done(buyer, a.customerUrl() + "/cancel-request", REASON);
        fetch(sellerA, SELLER + "/orders" + filter).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.PENDING_CANCELLATION").value(1))
                .andExpect(jsonPath("$.items[0].canPrepare").value(false));
        fetch(sellerB, SELLER + "/orders" + filter).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.PENDING_CANCELLATION").value(0));
    }

    @Test
    void repeatedTrackingDoesNotReinsertPreviousScansAndManagerCanAuditIt() throws Exception {
        place("COD");
        String shipment = ship(a);
        done(manager, shipment + "/tracking", UPDATE);
        done(manager, shipment + "/tracking", Map.of("location", "Kho Quận 9"));
        done(manager, shipment + "/tracking", UPDATE);
        fetch(buyer, a.customerUrl() + "/tracking").andExpect(jsonPath("$.events.length()").value(3));
        String id = shipment.substring(shipment.lastIndexOf('/') + 1);
        fetch(manager, MANAGER + "/audit-logs?entityType=SHIPMENT&entityId=" + id)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        fetch(manager, MANAGER + "/shipments?q=" + order.orderCode())
                .andExpect(status().isOk()).andExpect(jsonPath("$.stats.COD_PENDING").value(1))
                .andExpect(jsonPath("$.stats.COD_COLLECTED").value(0));
    }

    @Test
    void trackingFailureRollsBackShipmentAndConcurrentRetryCommitsOnlyOneHandoff() throws Exception {
        place("COD");
        prepare(a);
        String url = a.sellerUrl() + "/ship";
        send(sellerA, url, Map.of()).andExpect(status().isBadRequest());
        // The shipment ID is already allocated when this H2-only constraint rejects its first tracking entry.
        sql.execute("alter table shipment_tracking add constraint wf_fail_tracking check(description <> 'fail-insert')");
        try {
            send(sellerA, url, Map.of("providerId", providerId, "note", "fail-insert")).andExpect(status().isConflict());
        } finally {
            sql.execute("alter table shipment_tracking drop constraint wf_fail_tracking");
        }
        assertThat(state(a)).isEqualTo("PROCESSING");
        assertThat(number("select count(*) from shipments where shop_order_id=?",a.id())).isZero();
        assertThat(number("select count(*) from notifications where user_id=? and type='ORDER_SHIPPED'",buyer.getId()))
                .isZero();
        assertThat(race(() -> attempt(sellerA,url,handoff()), () -> attempt(sellerA,url,handoff())))
                .containsExactlyInAnyOrder(204,409);
        assertThat(state(a)).isEqualTo("SHIPPING");
        assertThat(number("""
                select count(*) from shipment_tracking t join shipments s on s.id=t.shipment_id
                where s.shop_order_id=? and t.status='IN_TRANSIT'
                """,a.id())).isOne();
        assertThat(number("select count(*) from notifications where user_id=? and type='ORDER_SHIPPED'",buyer.getId()))
                .isOne();
        assertStock(a, 3, 1);
    }

    @Test
    void partialCashAllowsReceiptReviewAndSellerReplyBeforeTheOtherShopShips() throws Exception {
        place("COD");
        var shipment = ship(a);
        send(manager, shipment + "/tracking", Map.of()).andExpect(status().isBadRequest());
        send(sellerA, a.sellerUrl() + "/ship", handoff()).andExpect(status().isConflict());
        send(buyer, a.customerUrl() + "/cancel", REASON).andExpect(status().isConflict());
        send(buyer, a.customerUrl() + "/cancel-request", REASON).andExpect(status().isConflict());
        send(manager, cod(a), a.cash()).andExpect(status().isConflict());
        assertThat(number("""
                select count(*) from shipments where shop_order_id=? and provider_id=? and shipping_fee=30000
                and shipped_at is not null and status='IN_TRANSIT'
                """, a.id(), providerId)).isOne();
        var tracking = value("select tracking_number from shipments where shop_order_id=?", a.id());
        assertThat(tracking).isNotBlank();
        fetch(manager, MANAGER + "/shipments?q=" + tracking).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].shipment.trackingNumber").value(tracking));
        fetch(manager, shipment).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(a.id()));
        fetch(other, a.customerUrl() + "/tracking").andExpect(status().isNotFound());
        done(manager, shipment + "/tracking", UPDATE);
        done(manager, shipment + "/tracking", UPDATE);
        fetch(buyer, a.customerUrl() + "/tracking").andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingNumber").value(tracking))
                .andExpect(jsonPath("$.events.length()").value(2))
                .andExpect(jsonPath("$.events[1].location").value("Thủ Đức"));
        done(manager, shipment + "/out-for-delivery", Map.of());
        send(buyer, shipment + "/deliver", Map.of()).andExpect(status().isForbidden());
        send(sellerA, shipment + "/deliver", Map.of()).andExpect(status().isForbidden());
        done(manager, shipment + "/deliver", Map.of());
        send(manager, shipment + "/deliver", Map.of()).andExpect(status().isConflict());
        assertThat(state(a)).isEqualTo("DELIVERED");
        assertThat(number("select count(*) from shipments where shop_order_id=? and delivered_at is not null", a.id()))
                .isOne();
        send(buyer, a.customerUrl() + "/confirm-receipt", Map.of()).andExpect(status().isConflict());
        send(sellerA, cod(a), a.cash()).andExpect(status().isForbidden());
        send(manager, cod(a), Map.of("amount", a.amount() + 1)).andExpect(status().isConflict());
        assertPayment("PENDING", 492000, 0);
        done(manager, cod(a), a.cash());
        send(manager, cod(a), a.cash()).andExpect(status().isConflict());
        assertPayment("PENDING", 492000, 192000);
        send(other, a.customerUrl() + "/confirm-receipt", Map.of()).andExpect(status().isNotFound());
        fetch(buyer, customerOrder()).andExpect(status().isOk())
                .andExpect(jsonPath("$.shops[?(@.id == " + a.id() + " && @.canConfirmReceipt == true)]").isNotEmpty());
        fetch(buyer, CUSTOMER + "/order-items/" + a.itemId() + "/review-eligibility")
                .andExpect(jsonPath("$.canReview").value(false));
        done(buyer, a.customerUrl() + "/confirm-receipt", Map.of());
        send(buyer, a.customerUrl() + "/confirm-receipt", Map.of()).andExpect(status().isConflict());
        send(buyer, a.customerUrl() + "/cancel", REASON).andExpect(status().isConflict());
        assertThat(state(b)).isEqualTo("PENDING");
        fetch(manager, MANAGER + "/orders/" + order.orderId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.aggregateStatus").value("Hoàn thành một phần"))
                .andExpect(jsonPath("$.collectedAmount").value(a.amount()));
        assertPayment("PENDING", 492000, 192000);
        reviewAndReply();
        assertThat(sql.queryForList("""
                select new_status from order_status_history
                where shop_order_id=? and changed_by is not null and created_at is not null order by id
                """, String.class, a.id()))
                .containsExactly("PENDING","CONFIRMED","PROCESSING","SHIPPING","DELIVERED","COMPLETED");
        assertThat(number("select count(*) from notifications where user_id=? and type='ORDER_DELIVERED'",buyer.getId())).isOne();
        assertThat(number("select count(*) from audit_logs where user_id=? and action='COD_COLLECTED'",manager.getId())).isOne();
        deliver(b);
        assertThat(value("select tracking_number from shipments where shop_order_id=?",b.id())).isNotEqualTo(tracking);
        done(admin, cod(b), b.cash());
        assertPayment("SUCCESS", 492000, 492000);
        assertStock(a, 3, 1);
        assertStock(b, 4, 1);
    }

    private void reviewAndReply() throws Exception {
        fetch(buyer, CUSTOMER + "/order-items/" + a.itemId() + "/review-eligibility")
                .andExpect(status().isOk()).andExpect(jsonPath("$.canReview").value(true));
        var response = mvc.perform(multipart(CUSTOMER + "/reviews").header("Authorization", bearer(buyer))
                        .param("orderItemId", Long.toString(a.itemId())).param("rating", "5")
                        .param("comment", "Đúng mô tả"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsByteArray()).get("id").asLong();
        mvc.perform(put(SELLER + "/reviews/" + id + "/reply").header("Authorization", bearer(sellerA))
                        .contentType("application/json").content(json.writeValueAsBytes(Map.of("reply", "Cảm ơn bạn"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sellerReply").value("Cảm ơn bạn"));
    }

    @Test
    void failedDeliveryRetainsStockAndDoesNotCollectCashUntilSuccessfulRetry() throws Exception {
        place("COD");
        var shipment = ship(a);
        done(manager, shipment + "/out-for-delivery", Map.of());
        send(manager, shipment + "/fail", Map.of("description"," ")).andExpect(status().isBadRequest());
        done(manager, shipment + "/fail", Map.of("description", "Khách hẹn giao lại"));
        send(manager, shipment + "/deliver", Map.of()).andExpect(status().isConflict());
        send(manager, cod(a), a.cash()).andExpect(status().isConflict());
        assertThat(state(a)).isEqualTo("SHIPPING");
        assertStock(a, 3, 1);
        assertPayment("PENDING",492000,0);
        fetch(buyer, a.customerUrl() + "/tracking").andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.events[2].description").value("Khách hẹn giao lại"));
        done(manager, shipment + "/retry", Map.of());
        done(manager, shipment + "/out-for-delivery", Map.of());
        done(manager, shipment + "/deliver", Map.of());
        done(manager, cod(a), a.cash());
        assertPayment("PENDING",492000,192000);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true,false})
    void cancellationBeforeOrAfterTheOtherReceiptReconcilesOnlyActiveParcels(boolean collectFirst) throws Exception {
        place("COD");
        deliver(a);
        if (collectFirst) done(manager, cod(a), a.cash());
        done(buyer, b.customerUrl() + "/cancel", REASON);
        send(manager, cod(b), b.cash()).andExpect(status().isConflict());
        if (!collectFirst) {
            assertPayment("PENDING",192000,0);
            done(manager, cod(a), a.cash());
        }
        assertPayment("SUCCESS",192000,192000);
        done(buyer, a.customerUrl() + "/confirm-receipt", Map.of());
        assertThat(state(a)).isEqualTo("COMPLETED");
        assertThat(state(b)).isEqualTo("CANCELLED");
        assertThat(number("select count(*) from voucher_usages where order_id=? and status='APPLIED'", order.orderId()))
                .isEqualTo(2);
        assertStock(a, 3, 1);
        assertStock(b, 5, 2);
        reviewAndReply();
    }

    @Test
    void duplicateBankCallbackOnlySettlesPaymentAndCannotUnlockReviewOrCollection() throws Exception {
        place("VIETQR");
        assertThat(callback()).isEqualTo(200);
        assertThat(callback()).isEqualTo(200);
        assertPayment("SUCCESS",492000,492000);
        assertThat(number("select count(*) from casso_events where payment_code=? and outcome='SUCCESS'",
                order.paymentCode())).isOne();
        assertThat(state(a)).isEqualTo("PENDING");
        assertThat(state(b)).isEqualTo("PENDING");
        mvc.perform(multipart(CUSTOMER + "/reviews").header("Authorization", bearer(buyer))
                        .param("orderItemId", Long.toString(a.itemId())).param("rating", "5"))
                .andExpect(status().isConflict());
        send(admin, cod(a).replace(MANAGER, "/api/admin"), a.cash()).andExpect(status().isConflict());
        assertStock(a,3,1);
        assertStock(b,4,1);
    }

    @Test
    void signedPaymentEnablesDispatchAndCreatesOnlyOnePendingRefundForTheCancelledShop() throws Exception {
        place("VIETQR");
        send(sellerA, a.sellerUrl() + "/confirm", Map.of()).andExpect(status().isConflict());
        assertThat(callback()).isEqualTo(200);
        assertPayment("SUCCESS",492000,492000);
        deliver(b);
        send(manager, cod(b), b.cash()).andExpect(status().isConflict());
        done(buyer, b.customerUrl() + "/confirm-receipt", Map.of());
        send(buyer, customerOrder() + "/cancel", REASON).andExpect(status().isConflict());
        done(buyer, a.customerUrl() + "/cancel", REASON);
        send(buyer, a.customerUrl() + "/cancel", REASON).andExpect(status().isConflict());
        assertPayment("SUCCESS",492000,492000);
        assertThat(number("select count(*) from cod_receipts where shop_order_id in (?,?)",a.id(),b.id())).isZero();
        assertThat(number("""
                select count(*) from refunds r join payments p on p.id=r.payment_id
                where r.shop_order_id=? and p.order_id=? and r.amount=192000 and r.status='PENDING'
                and r.refunded_at is null and p.status='SUCCESS'
                """,a.id(),order.orderId())).isOne();
        assertThat(number("select count(*) from refunds where shop_order_id in (?,?)",a.id(),b.id())).isOne();
        assertThat(number("select count(*) from notifications where user_id=? and type='REFUND_REQUESTED'",buyer.getId()))
                .isOne();
        fetch(manager, MANAGER + "/orders/" + order.orderId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.aggregateStatus").value("Hủy một phần"));
        assertThat(state(b)).isEqualTo("COMPLETED");
        assertStock(a, 5, 2);
        assertStock(b, 4, 1);
    }
}
