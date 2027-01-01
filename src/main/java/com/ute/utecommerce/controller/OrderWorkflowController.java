package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Fulfilment.*;
import com.ute.utecommerce.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OrderWorkflowController {
    private final OrderQueryService queries;
    private final OrderWorkflowService workflow;
    private final CancellationService cancellations;

    @GetMapping("/seller/shipping-providers")
    List<Carrier> providers(@AuthenticationPrincipal Long actor) {
        return queries.providers(actor);
    }

    @GetMapping("/seller/orders")
    Page<ParcelView> orders(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Filters filters) {
        return queries.sellerOrders(actor, filters);
    }

    @GetMapping("/seller/orders/{id}")
    ParcelView parcel(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        return queries.sellerOrder(actor, id);
    }

    @PostMapping("/seller/orders/{id}/confirm")
    @ResponseStatus(NO_CONTENT)
    void confirm(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        workflow.confirm(actor, id);
    }

    @PostMapping("/seller/orders/{id}/prepare")
    @ResponseStatus(NO_CONTENT)
    void prepare(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        workflow.prepare(actor, id);
    }

    @PostMapping("/seller/orders/{id}/ship")
    @ResponseStatus(NO_CONTENT)
    void ship(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @RequestBody Handover input) {
        workflow.ship(actor, id, input);
    }

    @GetMapping("/manager/orders")
    Page<ParcelView> managerOrders(@Valid @ModelAttribute Filters filters) {
        return queries.managerOrders(filters);
    }

    @GetMapping("/manager/orders/{orderId}")
    Summary order(@PathVariable @Positive Long orderId) {
        return queries.order(orderId);
    }

    @GetMapping("/manager/shipments")
    Page<ParcelView> shipments(@Valid @ModelAttribute Filters filters) {
        return queries.shipments(filters);
    }

    @GetMapping("/manager/shipments/{shipmentId}")
    ParcelView shipment(@PathVariable @Positive Long shipmentId) {
        return queries.shipment(shipmentId);
    }

    @PostMapping("/manager/shipments/{shipmentId}/{action:tracking|out-for-delivery|deliver|fail|retry}")
    @ResponseStatus(NO_CONTENT)
    void update(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long shipmentId,
                @PathVariable String action, @Valid @RequestBody(required = false) Update input) {
        workflow.update(actor, shipmentId, action, input == null ? new Update(null, null) : input);
    }

    @GetMapping("/customer/shop-orders/{id}/tracking")
    Delivery tracking(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        return queries.tracking(actor, id);
    }

    @PostMapping("/customer/shop-orders/{id}/confirm-receipt")
    @ResponseStatus(NO_CONTENT)
    void receive(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id) {
        workflow.receive(actor, id);
    }

    @PostMapping("/customer/shop-orders/{id}/cancel")
    @ResponseStatus(NO_CONTENT)
    void cancel(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @RequestBody Reason input) {
        cancellations.cancel(actor, id, input.reason());
    }

    @PostMapping("/customer/orders/{orderId}/cancel")
    @ResponseStatus(NO_CONTENT)
    void closeQr(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long orderId,
                 @Valid @RequestBody Reason input) {
        cancellations.closeQr(actor, orderId, input.reason());
    }

    @PostMapping("/customer/shop-orders/{id}/cancel-request")
    @ResponseStatus(NO_CONTENT)
    void request(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @Valid @RequestBody Reason input) {
        cancellations.request(actor, id, input.reason());
    }

    @GetMapping("/customer/cancellations")
    Page<Cancellation> customerRequests(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Filters filters) {
        return queries.customerRequests(actor, filters);
    }

    @GetMapping("/seller/cancellations")
    Page<Cancellation> sellerRequests(@AuthenticationPrincipal Long actor, @Valid @ModelAttribute Filters filters) {
        return queries.sellerRequests(actor, filters);
    }

    @GetMapping("/manager/cancellations")
    Page<Cancellation> managerRequests(@Valid @ModelAttribute Filters filters) {
        return queries.managerRequests(filters);
    }

    @PostMapping("/seller/cancellations/{id}/{action:approve|reject}")
    @ResponseStatus(NO_CONTENT)
    void sellerReview(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @PathVariable String action,
                      @Valid @RequestBody(required = false) Response input) {
        cancellations.sellerReview(actor, id, "approve".equals(action), input == null ? null : input.responseNote());
    }

    @PostMapping("/manager/cancellations/{id}/{action:approve|reject}")
    @ResponseStatus(NO_CONTENT)
    void managerReview(@AuthenticationPrincipal Long actor, @PathVariable @Positive Long id, @PathVariable String action,
                       @Valid @RequestBody(required = false) Response input) {
        cancellations.managerReview(actor, id, "approve".equals(action), input == null ? null : input.responseNote());
    }
}
