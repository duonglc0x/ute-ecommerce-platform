package com.ute.utecommerce;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CancellationWorkflowTests extends WorkflowFixture {
    private long requestCancellation() throws Exception {
        done(buyer, a.customerUrl() + "/cancel-request", REASON);
        return number("select id from order_cancel_requests where shop_order_id=? and status='PENDING'", a.id());
    }

    private void assertRestoredA() {
        assertThat(state(a)).isEqualTo("CANCELLED");
        assertStock(a, 5, 2);
        assertThat(number("""
                select count(*) from inventory_transactions where order_item_id=? and transaction_type='ORDER_CANCELLED'
                and quantity_delta=2 and stock_before=3 and stock_after=5
                """,a.itemId())).isOne();
        assertThat(number("select count(*) from order_status_history where shop_order_id=? and new_status='CANCELLED'",a.id()))
                .isOne();
        assertThat(value("select status from voucher_usages where shop_order_id=?",a.id())).isEqualTo("RELEASED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true,false})
    void confirmedAndProcessingRequestsNeedOneAuthorizedReviewer(boolean processing) throws Exception {
        place("COD");
        done(sellerA, a.sellerUrl() + "/confirm", Map.of());
        if (processing) done(sellerA, a.sellerUrl() + "/prepare", Map.of());
        send(buyer, a.customerUrl() + "/cancel", REASON).andExpect(status().isConflict());
        long request = requestCancellation();
        send(buyer, a.customerUrl() + "/cancel-request", REASON).andExpect(status().isConflict());
        if (processing) send(sellerA, a.sellerUrl() + "/ship", handoff()).andExpect(status().isConflict());
        else send(sellerA, a.sellerUrl() + "/prepare", Map.of()).andExpect(status().isConflict());
        fetch(sellerA, SELLER + "/cancellations").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(request));
        fetch(sellerB, SELLER + "/cancellations").andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        fetch(manager, MANAGER + "/cancellations?q=" + order.orderCode()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].shopOrderId").value(a.id()));
        fetch(other, CUSTOMER + "/cancellations").andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        String path = "/cancellations/" + request + "/approve";
        send(sellerB, SELLER + path, RESPONSE).andExpect(status().isNotFound());
        var reviewer = processing ? manager : sellerA;
        done(reviewer, (processing ? MANAGER : SELLER) + path, RESPONSE);
        send(manager, MANAGER + path, RESPONSE).andExpect(status().isConflict());
        send(sellerA, a.sellerUrl() + "/ship", handoff()).andExpect(status().isConflict());
        fetch(buyer, CUSTOMER + "/cancellations").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("APPROVED"));
        assertThat(number("""
                select count(*) from order_cancel_requests where id=? and requested_by=? and reviewed_by=?
                and reviewed_at is not null and status='APPROVED' and response_note=?
                """, request,buyer.getId(),reviewer.getId(),RESPONSE.get("responseNote"))).isOne();
        assertThat(number("select count(*) from audit_logs where action='CANCELLATION_APPROVED' and user_id=?",
                reviewer.getId())).isOne();
        assertRestoredA();
        assertStock(b, 4, 1);
        assertThat(state(b)).isEqualTo("PENDING");
        assertThat(value("select status from voucher_usages where order_id=? and shop_order_id is null",order.orderId()))
                .isEqualTo("APPLIED");
        assertPayment("PENDING",300000,0);
        done(buyer, b.customerUrl() + "/cancel", REASON);
        assertPayment("CANCELLED",0,0);
        assertStock(b, 5, 2);
        assertThat(number("select count(*) from voucher_usages where order_id=? and status='RELEASED'",order.orderId()))
                .isEqualTo(2);
    }

    @Test
    void rejectionNeedsAReasonAndUnlocksDispatchWithoutStockOrPaymentChanges() throws Exception {
        place("COD");
        prepare(a);
        String path = MANAGER + "/cancellations/" + requestCancellation() + "/reject";
        send(manager, path, Map.of("responseNote"," ")).andExpect(status().isBadRequest());
        send(sellerA, a.sellerUrl() + "/ship", handoff()).andExpect(status().isConflict());
        done(manager, path, RESPONSE);
        assertThat(state(a)).isEqualTo("PROCESSING");
        assertThat(value("select status from order_cancel_requests where shop_order_id=?",a.id())).isEqualTo("REJECTED");
        assertThat(number("select count(*) from notifications where user_id=? and type='CANCELLATION_REJECTED'",buyer.getId()))
                .isOne();
        done(sellerA, a.sellerUrl() + "/ship", handoff());
        assertStock(a, 3, 1);
        assertPayment("PENDING",492000,0);
    }

    @Test
    void unpaidSharedQrCanOnlyBeCancelledAsAWholeAndLateCallbackCannotReopenIt() throws Exception {
        place("VIETQR");
        send(buyer, a.customerUrl() + "/cancel", REASON).andExpect(status().isConflict());
        send(other, customerOrder() + "/cancel", REASON).andExpect(status().isNotFound());
        assertStock(a, 3, 1);
        assertPayment("PENDING",492000,0);
        done(buyer, customerOrder() + "/cancel", REASON);
        assertThat(callback()).isEqualTo(200);
        fetch(buyer, CUSTOMER + "/payments/" + order.paymentCode() + "/qr")
                .andExpect(status().isOk()).andExpect(jsonPath("$.canPay").value(false))
                .andExpect(jsonPath("$.qrUrl").doesNotExist());
        assertThat(value("select status from payment_sessions where session_code=?",order.paymentCode())).isNotEqualTo("PENDING");
        assertThat(number("select count(*) from refunds where shop_order_id in (?,?)",a.id(),b.id())).isZero();
        assertThat(number("select count(*) from voucher_usages where order_id=? and status='RELEASED'",order.orderId()))
                .isEqualTo(2);
        assertPayment("CANCELLED",492000,0);
        assertRestoredA();
        assertStock(b, 5, 2);
        assertThat(state(b)).isEqualTo("CANCELLED");
    }

    @Test
    void stockFailureRollsBackReviewStatusVouchersPaymentAndNotifications() throws Exception {
        place("COD");
        prepare(a);
        var request = requestCancellation();
        // This H2-only constraint fails the new ledger entry after approval has started.
        sql.execute("alter table inventory_transactions add constraint wf_fail_restore check(order_item_id <> "
                + a.itemId() + " or quantity_delta <= 0)");
        try {
            send(manager, MANAGER + "/cancellations/" + request + "/approve", RESPONSE).andExpect(status().isConflict());
        } finally {
            sql.execute("alter table inventory_transactions drop constraint wf_fail_restore");
        }
        assertThat(state(a)).isEqualTo("PROCESSING");
        assertThat(value("select status from order_cancel_requests where id=?",request)).isEqualTo("PENDING");
        assertThat(number("select count(*) from order_status_history where shop_order_id=? and new_status='CANCELLED'",a.id()))
                .isZero();
        assertThat(number("select count(*) from audit_logs where user_id=?",manager.getId())).isZero();
        assertThat(number("select count(*) from notifications where user_id=? and type='CANCELLATION_APPROVED'",buyer.getId()))
                .isZero();
        assertThat(number("select count(*) from voucher_usages where order_id=? and status='APPLIED'",order.orderId()))
                .isEqualTo(2);
        assertStock(a, 3, 1);
        assertPayment("PENDING",492000,0);
    }

    @Test
    void concurrentImmediateCancellationsRestoreOneShopExactlyOnce() throws Exception {
        place("COD");
        String url = a.customerUrl() + "/cancel";
        send(buyer, url, Map.of("reason", " ")).andExpect(status().isBadRequest());
        assertThat(race(() -> attempt(buyer,url,REASON), () -> attempt(buyer,url,REASON)))
                .containsExactlyInAnyOrder(204,409);
        assertRestoredA();
        assertStock(b, 4, 1);
        assertPayment("PENDING",300000,0);
    }

    @Test
    void racingSellerAndManagerCanApproveOnlyOnce() throws Exception {
        place("COD");
        prepare(a);
        String path = "/cancellations/" + requestCancellation() + "/approve";
        assertThat(race(() -> attempt(manager,MANAGER + path,RESPONSE), () -> attempt(sellerA,SELLER + path,RESPONSE)))
                .containsExactlyInAnyOrder(204,409);
        assertRestoredA();
        assertThat(number("select count(*) from notifications where user_id=? and type='CANCELLATION_APPROVED'",buyer.getId()))
                .isOne();
        assertPayment("PENDING",300000,0);
    }

    @Test
    void confirmAndDirectCancellationAreMutuallyExclusive() throws Exception {
        place("COD");
        var results = race(() -> attempt(sellerA,a.sellerUrl() + "/confirm",Map.of()),
                () -> attempt(buyer,a.customerUrl() + "/cancel",REASON));
        assertThat(results).containsExactlyInAnyOrder(204,409);
        if (results.getFirst() == 204) {
            assertThat(state(a)).isEqualTo("CONFIRMED");
            assertStock(a, 3, 1);
            assertPayment("PENDING",492000,0);
        } else {
            assertRestoredA();
            assertPayment("PENDING",300000,0);
        }
    }

    @Test
    void dispatchAndCancellationRequestCannotBothCommit() throws Exception {
        place("COD");
        prepare(a);
        var results = race(() -> attempt(sellerA,a.sellerUrl() + "/ship",handoff()),
                () -> attempt(buyer,a.customerUrl() + "/cancel-request",REASON));
        assertThat(results).containsExactlyInAnyOrder(204,409);
        boolean shipped = results.getFirst() == 204;
        assertThat(state(a)).isEqualTo(shipped ? "SHIPPING" : "PROCESSING");
        assertThat(number("select count(*) from shipments where shop_order_id=?",a.id())).isEqualTo(shipped ? 1 : 0);
        assertThat(number("select count(*) from order_cancel_requests where shop_order_id=?",a.id())).isEqualTo(shipped ? 0 : 1);
        assertStock(a, 3, 1);
    }

    @Test
    void concurrentCashCollectionHasOneReceiptAndOneNotice() throws Exception {
        place("COD");
        deliver(a);
        assertThat(race(() -> attempt(manager,cod(a),a.cash()), () -> attempt(admin,cod(a),a.cash())))
                .containsExactlyInAnyOrder(204,409);
        assertThat(number("""
                select count(*) from cod_receipts where shop_order_id=? and amount=192000
                and collected_at is not null and collected_by in (?,?)
                """,a.id(),manager.getId(),admin.getId())).isOne();
        assertThat(number("select count(*) from notifications where user_id=? and type='COD_COLLECTED'",buyer.getId()))
                .isOne();
        assertPayment("PENDING",492000,192000);
    }

    @Test
    void callbackRacingWholeOrderCancellationLeavesOneConsistentOutcome() throws Exception {
        place("VIETQR");
        var results = race(this::callback, () -> attempt(buyer,customerOrder() + "/cancel",REASON));
        assertThat(results.getFirst()).isEqualTo(200);
        assertThat(results.getLast()).isIn(204,409);
        if (results.getLast() == 204) {
            assertPayment("CANCELLED",492000,0);
            assertRestoredA();
            assertStock(b, 5, 2);
        } else {
            assertPayment("SUCCESS",492000,492000);
            assertThat(state(a)).isEqualTo("PENDING");
            assertThat(state(b)).isEqualTo("PENDING");
            assertStock(a, 3, 1);
            assertStock(b, 4, 1);
        }
        assertThat(number("select count(*) from refunds where shop_order_id in (?,?)",a.id(),b.id())).isZero();
    }

    @Test
    void expiryAndCancellationDoNotRestoreTheSharedQrTwice() throws Exception {
        place("VIETQR");
        // Simulate elapsed time on the test session without changing any business status.
        sql.update("update payment_sessions set expires_at='2001-01-01' where session_code=?",order.paymentCode());
        var results = race(() -> { payments.expire(order.paymentCode()); return 200; },
                () -> attempt(buyer,customerOrder() + "/cancel",REASON));
        assertThat(results.getLast()).isIn(204,409);
        assertPayment("CANCELLED",492000,0);
        assertThat(state(a)).isEqualTo("CANCELLED");
        assertThat(state(b)).isEqualTo("CANCELLED");
        assertStock(a, 5, 2);
        assertStock(b, 5, 2);
        assertThat(number("""
                select count(*) from order_status_history where shop_order_id in (?,?) and new_status='CANCELLED'
                """,a.id(),b.id())).isEqualTo(2);
        assertThat(number("select count(*) from voucher_usages where order_id=? and status='RELEASED'",order.orderId()))
                .isEqualTo(2);
    }
}
