package com.ute.utecommerce.service;

import com.ute.utecommerce.constant.ShopOrderStatus;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.ute.utecommerce.constant.ShopOrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderRulesTests {
    @Test
    void onlyExplicitEdgesAreAcceptedAndACancellationFreezesFulfilment() {
        var allowed = Map.of(PENDING, Set.of(CONFIRMED, CANCELLED), CONFIRMED, Set.of(PROCESSING),
                PROCESSING, Set.of(SHIPPING), SHIPPING, Set.of(DELIVERED), DELIVERED, Set.of(COMPLETED));
        for (var from : ShopOrderStatus.values()) {
            for (var to : ShopOrderStatus.values()) {
                assertThat(OrderRules.allows(from, to, false)).isEqualTo(allowed.getOrDefault(from, Set.of()).contains(to));
                assertThat(OrderRules.allows(from, to, true))
                        .isEqualTo(to == CANCELLED && (from == PROCESSING || from == CONFIRMED));
            }
        }
    }

    @Test
    void shipmentsRequireAnAttemptBeforeDeliveryAndFailureIsRecoverable() {
        assertThat(OrderWorkflowService.shipmentStep("IN_TRANSIT", "out-for-delivery")).isEqualTo("OUT_FOR_DELIVERY");
        assertThat(OrderWorkflowService.shipmentStep("OUT_FOR_DELIVERY", "fail")).isEqualTo("FAILED");
        assertThat(OrderWorkflowService.shipmentStep("FAILED", "retry")).isEqualTo("IN_TRANSIT");
        assertThat(OrderWorkflowService.shipmentStep("OUT_FOR_DELIVERY", "deliver")).isEqualTo("DELIVERED");
        for (String status : List.of("IN_TRANSIT", "FAILED", "DELIVERED", "CANCELLED")) {
            assertThatThrownBy(() -> OrderWorkflowService.shipmentStep(status, "deliver"))
                    .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        }
    }

    @Test
    void aggregateIsIndependentOfParcelOrder() {
        assertThat(OrderRules.aggregate(List.of(PROCESSING, DELIVERED))).isEqualTo("Giao một phần");
        assertThat(OrderRules.aggregate(List.of(COMPLETED, SHIPPING))).isEqualTo("Hoàn thành một phần");
        assertThat(OrderRules.aggregate(List.of(COMPLETED, CANCELLED))).isEqualTo("Hủy một phần");
        assertThat(OrderRules.aggregate(List.of(CANCELLED, COMPLETED))).isEqualTo("Hủy một phần");
        assertThat(OrderRules.aggregate(List.of(CANCELLED, CANCELLED))).isEqualTo("Đã hủy");
    }
}
